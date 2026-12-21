package ai.tradepilot.user.keys;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.exchange.ApiKeyPair;
import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.user.auth.SecretCipher;
import ai.tradepilot.user.auth.TwoFactorProperties;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** Saving, checking and serving the Delta key from Settings (ADR-0057). */
class ExchangeKeyServiceTest {

  private static final UUID ME = UUID.randomUUID();
  private static final UUID OTHER = UUID.randomUUID();
  private static final String KEY = "abcdEFGH1234wxyz";
  private static final String SECRET = "s3cretS3cretS3cretS3cret";

  private final MemoryKeys store = new MemoryKeys();
  private final ExchangeGateway gateway = mock(ExchangeGateway.class);
  private ExchangeKeyService service;

  @BeforeEach
  void setUp() {
    service = service(cipher(Base64.getEncoder().encodeToString(new byte[32])));
  }

  @Test
  void savesEncryptedAndServesTheKeyAtOnce() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);

    ExchangeKeyService.SaveResult result = service.save(ME, "  " + KEY + "\n", SECRET);

    assertThat(result.check()).isEqualTo(ExchangeKeyService.Check.ACCEPTED);
    assertThat(result.status().saved()).isTrue();
    assertThat(result.status().keyHint()).isEqualTo("wxyz");
    assertThat(result.status().source()).isEqualTo(ExchangeKeyService.Source.SETTINGS);
    ExchangeKey row = store.rows.get(ME + ":TESTNET");
    assertThat(row.apiKeyCipher()).startsWith("v1:").doesNotContain(KEY);
    assertThat(row.apiSecretCipher()).doesNotContain(SECRET);
    assertThat(service.active()).contains(new ApiKeyPair(KEY, SECRET));
  }

  @Test
  void refusedKeyIsRolledBackToThePreviousOne() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);
    service.save(ME, KEY, SECRET);
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD"))
        .thenThrow(new ExchangeAuthException("401", "invalid_api_key"));

    assertThatThrownBy(() -> service.save(ME, "wrongWRONG9999", SECRET))
        .isInstanceOfSatisfying(
            ExchangeKeyException.class,
            e -> assertThat(e.reason()).isEqualTo(ExchangeKeyException.Reason.REFUSED));

    assertThat(service.active()).contains(new ApiKeyPair(KEY, SECRET));
    assertThat(service.status(ME).keyHint()).isEqualTo("wxyz");
  }

  @Test
  void refusedFirstKeyLeavesNothingSaved() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD"))
        .thenThrow(new ExchangeAuthException("401", "invalid_api_key"));

    assertThatThrownBy(() -> service.save(ME, KEY, SECRET))
        .isInstanceOf(ExchangeKeyException.class);

    assertThat(store.rows).isEmpty();
    assertThat(service.active()).isEmpty();
  }

  @Test
  void unreachableDeltaKeepsTheKeyUnchecked() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD"))
        .thenThrow(new ExchangeException("503", "down", true, null));

    ExchangeKeyService.SaveResult result = service.save(ME, KEY, SECRET);

    assertThat(result.check()).isEqualTo(ExchangeKeyService.Check.NOT_CHECKED);
    assertThat(service.active()).isPresent();
  }

  @Test
  void keyOfAnAccountNotTradingOnDeltaIsSavedButNotUsedOrChecked() {
    store.exchangeAccount = OTHER;

    ExchangeKeyService.SaveResult result = service.save(ME, KEY, SECRET);

    assertThat(result.check()).isEqualTo(ExchangeKeyService.Check.NOT_CHECKED);
    assertThat(service.active()).isEmpty();
    verify(gateway, never()).getBalance("USD");
  }

  @Test
  void removeFallsBackToEnv() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);
    when(gateway.tradingConfigured(ExchangeVenue.TESTNET)).thenReturn(true);
    service.save(ME, KEY, SECRET);

    ExchangeKeyService.Status status = service.remove(ME);

    assertThat(status.saved()).isFalse();
    assertThat(status.source()).isEqualTo(ExchangeKeyService.Source.ENV);
    assertThat(service.active()).isEmpty();
  }

  @Test
  void rejectsMalformedPaste() {
    assertThatThrownBy(() -> service.save(ME, "has space in it", SECRET))
        .isInstanceOfSatisfying(
            ExchangeKeyException.class,
            e -> assertThat(e.reason()).isEqualTo(ExchangeKeyException.Reason.INVALID));
    assertThatThrownBy(() -> service.save(ME, KEY, "short"))
        .isInstanceOf(ExchangeKeyException.class);
    assertThat(store.rows).isEmpty();
  }

  @Test
  void withoutEncryptionKeyNothingCanBeSaved() {
    ExchangeKeyService off = service(cipher(""));

    assertThat(off.status(ME).available()).isFalse();
    assertThatThrownBy(() -> off.save(ME, KEY, SECRET))
        .isInstanceOfSatisfying(
            ExchangeKeyException.class,
            e -> assertThat(e.reason()).isEqualTo(ExchangeKeyException.Reason.UNAVAILABLE));
  }

  @Test
  void unreadableOwnerKeyBlocksFallback() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);
    service.save(ME, KEY, SECRET);
    byte[] other = new byte[32];
    other[0] = 1;

    ExchangeKeyService rotated = service(cipher(Base64.getEncoder().encodeToString(other)));

    assertThatThrownBy(rotated::active).isInstanceOf(ExchangeKeyException.class);
  }

  @Test
  void realAccountKeyIsKeptApartAndCheckedOnTheRealAccount() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);
    when(gateway.getBalance(ExchangeVenue.LIVE, "USD")).thenReturn(BigDecimal.ONE);
    service.save(ME, KEY, SECRET);

    ExchangeKeyService.SaveResult live =
        service.save(ME, ExchangeVenue.LIVE, "liveLIVE5678abcd", "liveSecretLiveSecret");

    assertThat(live.check()).isEqualTo(ExchangeKeyService.Check.ACCEPTED);
    assertThat(live.status().venue()).isEqualTo(ExchangeVenue.LIVE);
    assertThat(live.status().keyHint()).isEqualTo("abcd");
    verify(gateway).getBalance(ExchangeVenue.LIVE, "USD");
    assertThat(service.active(ExchangeVenue.LIVE))
        .contains(new ApiKeyPair("liveLIVE5678abcd", "liveSecretLiveSecret"));
    assertThat(service.active(ExchangeVenue.TESTNET)).contains(new ApiKeyPair(KEY, SECRET));
    assertThat(service.status(ME, ExchangeVenue.TESTNET).keyHint()).isEqualTo("wxyz");
  }

  @Test
  void refusedRealAccountKeyLeavesTheTestnetKeyAlone() {
    when(gateway.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);
    when(gateway.getBalance(ExchangeVenue.LIVE, "USD"))
        .thenThrow(new ExchangeAuthException("401", "invalid_api_key"));
    service.save(ME, KEY, SECRET);

    assertThatThrownBy(
            () -> service.save(ME, ExchangeVenue.LIVE, "liveLIVE5678abcd", "liveSecretLiveSecret"))
        .isInstanceOf(ExchangeKeyException.class);

    assertThat(service.active(ExchangeVenue.LIVE)).isEmpty();
    assertThat(service.active(ExchangeVenue.TESTNET)).contains(new ApiKeyPair(KEY, SECRET));
  }

  @Test
  void secretNeverAppearsInToString() {
    assertThat(new ApiKeyPair(KEY, SECRET).toString()).doesNotContain(SECRET).doesNotContain(KEY);
  }

  /** Builds the service over the in-memory store and mocked gateway. */
  @SuppressWarnings("unchecked")
  private ExchangeKeyService service(SecretCipher cipher) {
    ObjectProvider<ExchangeGateway> provider = mock(ObjectProvider.class);
    when(provider.getIfAvailable()).thenReturn(gateway);
    return new ExchangeKeyService(
        store,
        cipher,
        provider,
        Clock.fixed(Instant.parse("2026-12-14T08:00:00Z"), ZoneOffset.UTC));
  }

  /** A cipher with the given Base64 key; blank means switched off. */
  private static SecretCipher cipher(String key) {
    return new SecretCipher(
        new TwoFactorProperties(key, "TradePilot", Duration.ofMinutes(5), 3, 4));
  }

  /** In-memory store; {@link #exchangeAccount} mimics trading_account mode EXCHANGE. */
  private static final class MemoryKeys implements ExchangeKeyRepository {
    final Map<String, ExchangeKey> rows = new HashMap<>();
    UUID exchangeAccount;

    @Override
    public Optional<ExchangeKey> find(UUID userId, ExchangeVenue venue) {
      return Optional.ofNullable(rows.get(userId + ":" + venue));
    }

    @Override
    public Optional<ExchangeKey> findActive(ExchangeVenue venue) {
      if (exchangeAccount != null) {
        return find(exchangeAccount, venue);
      }
      return rows.values().stream()
          .filter(k -> k.venue() == venue)
          .max((a, b) -> a.createdAt().compareTo(b.createdAt()));
    }

    @Override
    public void requireMutable(UUID userId, ExchangeVenue venue) {}

    @Override
    public void save(ExchangeKey key) {
      rows.put(key.userId() + ":" + key.venue(), key);
    }

    @Override
    public boolean delete(UUID userId, ExchangeVenue venue) {
      return rows.remove(userId + ":" + venue) != null;
    }
  }
}
