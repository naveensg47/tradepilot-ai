package ai.tradepilot.execution.autopilot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests switching between paper and exchange orders. */
class TradingAccountServiceTest {

  static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private final Map<UUID, TradingMode> modes = new HashMap<>();
  private final List<String> steps = new ArrayList<>();
  private TradingAccountService service;

  @Test
  void staleExchangeModeCannotAuthorizeAnotherAccount() {
    modes.put(OTHER, TradingMode.EXCHANGE);
    assertThat(service.modeOf(OTHER)).isEqualTo(TradingMode.PAPER);
    assertThat(service.exchangeAccount()).isEmpty();
  }

  @BeforeEach
  void setUp() {
    when(exchange.tradingConfigured()).thenReturn(true);
    when(exchange.isTestnet()).thenReturn(true);
    TradingAccountRepository repository =
        new TradingAccountRepository() {
          @Override
          public TradingMode modeOf(UUID userId) {
            return modes.getOrDefault(userId, TradingMode.PAPER);
          }

          @Override
          public Optional<UUID> exchangeAccount() {
            return modes.entrySet().stream()
                .filter(e -> e.getValue() == TradingMode.EXCHANGE)
                .map(Map.Entry::getKey)
                .findFirst();
          }

          @Override
          public void setMode(UUID userId, TradingMode mode, Instant at) {
            steps.add("write " + mode);
            modes.put(userId, mode);
          }

          @Override
          public void lockCredentials() {
            steps.add("lock");
          }
        };
    service =
        new TradingAccountService(
            repository,
            exchange,
            TradingProperties.defaults(),
            Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC),
            ExchangeOwner.of(OWNER));
  }

  @Test
  void paperIsTheDefaultAndExchangeCanBeSwitchedOnAndOff() {
    assertThat(service.modeOf(OWNER)).isEqualTo(TradingMode.PAPER);

    service.setMode(OWNER, TradingMode.EXCHANGE);
    assertThat(service.exchangeAccount()).contains(OWNER);

    service.setMode(OWNER, TradingMode.PAPER);
    assertThat(service.exchangeAccount()).isEmpty();
  }

  @Test
  void paperSwitchDoesNotTransferOwnership() {
    service.setMode(OWNER, TradingMode.EXCHANGE);
    service.setMode(OWNER, TradingMode.PAPER);
    assertThatThrownBy(() -> service.setMode(OTHER, TradingMode.EXCHANGE))
        .hasMessageContaining("designated exchange owner");
  }

  @Test
  void exchangeNeedsAKey() {
    when(exchange.tradingConfigured()).thenReturn(false);

    assertThatThrownBy(() -> service.setMode(OWNER, TradingMode.EXCHANGE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("credentials.md");
  }

  @Test
  void realMoneyStaysOffUntilTheGoLiveGate() {
    when(exchange.isTestnet()).thenReturn(false);

    assertThat(service.exchangeBlocker(OWNER))
        .hasValueSatisfying(b -> assertThat(b).contains("real-money"));
    assertThatThrownBy(() -> service.setMode(OWNER, TradingMode.EXCHANGE))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void onlyOneAccountUsesTheKey() {
    service.setMode(OWNER, TradingMode.EXCHANGE);

    assertThatThrownBy(() -> service.setMode(OTHER, TradingMode.EXCHANGE))
        .hasMessageContaining("designated exchange owner");
    assertThat(service.modeOf(OTHER)).isEqualTo(TradingMode.PAPER);
  }

  /** IR-12: a switch to exchange orders takes the key-change lock before it checks or writes. */
  @Test
  void switchToExchangeTakesTheCredentialLockFirst() {
    service.setMode(OWNER, TradingMode.EXCHANGE);
    service.setMode(OWNER, TradingMode.PAPER);

    assertThat(steps).containsExactly("lock", "write EXCHANGE", "write PAPER");
  }
}
