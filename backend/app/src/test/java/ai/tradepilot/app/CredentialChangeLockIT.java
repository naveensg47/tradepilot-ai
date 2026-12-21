package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.autopilot.TradingAccountRepository;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.user.keys.ExchangeKey;
import ai.tradepilot.user.keys.ExchangeKeyException;
import ai.tradepilot.user.keys.ExchangeKeyRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * IR-12 on a real PostgreSQL: a change of the saved exchange key and a switch to exchange orders
 * take one lock, so neither can slip between the other's check and write. Synthetic owner and key,
 * mocked exchange: nothing leaves the test.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "tradepilot.trading.exchange-owner-id=" + CredentialChangeLockIT.OWNER)
@Import(PostgresTestContainer.class)
class CredentialChangeLockIT {

  static final String OWNER = "00000000-0000-0000-0000-00000000c012";
  private static final UUID OWNER_ID = UUID.fromString(OWNER);

  @Autowired private JdbcClient jdbc;
  @Autowired private ExchangeKeyRepository keys;
  @Autowired private TradingAccountRepository accounts;
  @Autowired private TradingAccountService accountService;
  @Autowired private TransactionTemplate tx;
  @MockitoBean private ExchangeGateway exchange;

  /** A fresh owner on paper with no key and no trades; the mocked exchange is a testnet. */
  @BeforeEach
  void owner() {
    jdbc.sql("DELETE FROM exchange_api_key").update();
    jdbc.sql("DELETE FROM trading_account").update();
    jdbc.sql(
            "INSERT INTO app_user(id,email,password_hash,role,status,created_at)"
                + " VALUES (:id,'owner-c012@example.invalid','fake','USER','ACTIVE',now())"
                + " ON CONFLICT DO NOTHING")
        .param("id", OWNER_ID)
        .update();
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.isTestnet()).thenReturn(true);
  }

  /** While paper and flat, the owner may change the key. */
  @Test
  void keyChangesFreelyOnPaper() {
    keys.saveIfMutable(key("aaaa"));

    assertThat(keys.find(OWNER_ID, ExchangeVenue.TESTNET))
        .hasValueSatisfying(k -> assertThat(k.keyHint()).isEqualTo("aaaa"));
    assertThat(keys.deleteIfMutable(OWNER_ID, ExchangeVenue.TESTNET)).isTrue();
  }

  /**
   * A key change that starts while a switch to exchange orders is between its check and its write
   * waits, then sees exchange mode and is refused: the key never changes under live trading.
   */
  @Test
  void keyChangeWaitsForTheSwitchThenIsRefused() throws Exception {
    keys.saveIfMutable(key("aaaa"));
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    CompletableFuture<Void> toExchange =
        CompletableFuture.runAsync(() ->
            tx.executeWithoutResult(s -> {
              accounts.lockCredentials();
              locked.countDown();
              await(release);
              accounts.setMode(OWNER_ID, TradingMode.EXCHANGE, Instant.now());
            }));
    assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

    CompletableFuture<Void> rotate =
        CompletableFuture.runAsync(() -> keys.saveIfMutable(key("bbbb")));
    assertThatThrownBy(() -> rotate.get(500, TimeUnit.MILLISECONDS))
        .isInstanceOf(TimeoutException.class);

    release.countDown();
    toExchange.get(10, TimeUnit.SECONDS);
    assertThatThrownBy(() -> rotate.get(10, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(ExchangeKeyException.class);
    assertThat(keys.find(OWNER_ID, ExchangeVenue.TESTNET))
        .hasValueSatisfying(k -> assertThat(k.keyHint()).isEqualTo("aaaa"));
    assertThatThrownBy(() -> keys.deleteIfMutable(OWNER_ID, ExchangeVenue.TESTNET))
        .isInstanceOf(ExchangeKeyException.class);
  }

  /** A switch to exchange orders waits while a key change holds the lock, then goes ahead. */
  @Test
  void switchToExchangeWaitsForAKeyChange() throws Exception {
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    CompletableFuture<Void> rotate =
        CompletableFuture.runAsync(() ->
            tx.executeWithoutResult(s -> {
              keys.saveIfMutable(key("cccc"));
              locked.countDown();
              await(release);
            }));
    assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

    CompletableFuture<TradingMode> toExchange =
        CompletableFuture.supplyAsync(() -> accountService.setMode(OWNER_ID, TradingMode.EXCHANGE));
    assertThatThrownBy(() -> toExchange.get(500, TimeUnit.MILLISECONDS))
        .isInstanceOf(TimeoutException.class);

    release.countDown();
    rotate.get(10, TimeUnit.SECONDS);
    assertThat(toExchange.get(10, TimeUnit.SECONDS)).isEqualTo(TradingMode.EXCHANGE);
    assertThat(keys.find(OWNER_ID, ExchangeVenue.TESTNET))
        .hasValueSatisfying(k -> assertThat(k.keyHint()).isEqualTo("cccc"));
  }

  /** A synthetic key row for the owner; the ciphers are placeholders, never decrypted here. */
  private static ExchangeKey key(String hint) {
    return new ExchangeKey(
        OWNER_ID,
        ExchangeVenue.TESTNET,
        "synthetic-key-" + hint,
        "synthetic-secret",
        hint,
        Instant.now());
  }

  /** Waits for the latch, failing the step if it never opens. */
  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) {
        throw new IllegalStateException("test latch never opened");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
