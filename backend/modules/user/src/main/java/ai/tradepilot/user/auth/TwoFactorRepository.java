package ai.tradepilot.user.auth;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Storage for authenticator secrets ({@link TwoFactorSecret}) and their one-time recovery codes.
 * Every write that could race (two sign-ins with the same code, two uses of one recovery code) is a
 * conditional update, so the database decides which one wins.
 */
public interface TwoFactorRepository {

  /**
   * Finds the secret of an account.
   *
   * @param userId account id
   * @return the row, or empty when setup was never started
   */
  Optional<TwoFactorSecret> find(UUID userId);

  /**
   * Stores a new, not yet confirmed secret, replacing an unfinished one. Never replaces a secret
   * that is already switched on.
   *
   * @param userId account id
   * @param secretCipher encrypted secret
   * @param at now
   * @return false when two-step sign-in is already on for this account
   */
  boolean savePending(UUID userId, String secretCipher, Instant at);

  /**
   * Switches it on and stores fresh recovery codes, replacing any older ones.
   *
   * @param userId account id
   * @param step the 30-second step of the code that confirmed it
   * @param recoveryCodeHashes SHA-256 hashes of the new recovery codes
   * @param at now
   * @return false when it was already on or setup was never started
   */
  boolean enable(UUID userId, long step, List<String> recoveryCodeHashes, Instant at);

  /**
   * Records that a code for this step was used, only if no code for this or a later step was.
   *
   * @param userId account id
   * @param step the 30-second step of the accepted code
   * @return false when the code was already used (replay)
   */
  boolean markStepUsed(UUID userId, long step);

  /**
   * Uses up one recovery code.
   *
   * @param userId account id
   * @param codeHash SHA-256 of the typed code
   * @param at now
   * @return false when the code is unknown or was already used
   */
  boolean useRecoveryCode(UUID userId, String codeHash, Instant at);

  /**
   * Counts recovery codes that are still unused.
   *
   * @param userId account id
   * @return unused codes
   */
  int recoveryCodesLeft(UUID userId);

  /**
   * Removes the secret and all recovery codes: two-step sign-in is off.
   *
   * @param userId account id
   */
  void delete(UUID userId);
}
