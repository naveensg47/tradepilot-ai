package ai.tradepilot.user.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * Table {@code user_two_factor}: why it exists. A password alone is one leaked or reused secret
 * away from someone else controlling a trading account. Two-step sign-in adds a code from the
 * trader's phone, and the server needs the shared authenticator secret to check that code. One row
 * per account that started setting it up; the secret is stored encrypted (see {@link
 * SecretCipher}).
 *
 * @param userId account the secret belongs to
 * @param secretCipher encrypted shared secret
 * @param enabledAt when the first correct code switched it on; null while setup is unfinished
 * @param lastUsedStep the last 30-second step a code was accepted for, so a code cannot be reused
 * @param createdAt when setup started
 */
public record TwoFactorSecret(
    UUID userId, String secretCipher, Instant enabledAt, long lastUsedStep, Instant createdAt) {

  /** Returns whether the first code was confirmed, so sign-in now asks for a code. */
  public boolean enabled() {
    return enabledAt != null;
  }
}
