package ai.tradepilot.user.keys;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Instant;
import java.util.UUID;

/**
 * One row of table {@code exchange_api_key} (Flyway V33).
 *
 * <p>Table exchange_api_key: why it exists. The trader should be able to add or change the exchange
 * key from the app, without editing {@code .env} and restarting, and each account needs its own key
 * once there is more than one trader. Key and secret are stored AES-GCM encrypted, so a database
 * backup alone cannot place trades.
 *
 * @param userId account that owns the key
 * @param venue Delta account the key belongs to, testnet or real (Flyway V62, ADR-0109)
 * @param apiKeyCipher encrypted API key
 * @param apiSecretCipher encrypted API secret
 * @param keyHint last four characters of the API key, in clear
 * @param createdAt when it was saved
 */
public record ExchangeKey(
    UUID userId,
    ExchangeVenue venue,
    String apiKeyCipher,
    String apiSecretCipher,
    String keyHint,
    Instant createdAt) {

  /** Never prints the encrypted values either, to keep logs clean. */
  @Override
  public String toString() {
    return "ExchangeKey[userId="
        + userId
        + ", venue="
        + venue
        + ", keyHint="
        + keyHint
        + ", createdAt="
        + createdAt
        + "]";
  }
}
