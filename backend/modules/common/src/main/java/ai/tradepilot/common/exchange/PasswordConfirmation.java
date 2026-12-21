package ai.tradepilot.common.exchange;

import java.util.UUID;

/**
 * Checks a signed-in trader's password again before a step that risks real money (ADR-0109), such
 * as switching to the real Delta account. A port: the user module, which holds password hashes,
 * answers; the web layer asks without seeing the hash.
 */
public interface PasswordConfirmation {

  /**
   * Whether the typed password is this account's password.
   *
   * @param userId the signed-in account
   * @param password the password as typed
   * @return {@code true} when it matches
   */
  boolean matches(UUID userId, String password);
}
