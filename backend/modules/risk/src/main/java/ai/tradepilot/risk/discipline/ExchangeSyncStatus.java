package ai.tradepilot.risk.discipline;

import java.util.Optional;
import java.util.UUID;

/**
 * Port: whether an account's trades still match what the exchange shows (Phase 2c, ADR-0024).
 * Reconciliation implements it. A mismatch, such as a position the app did not open or an open
 * trade without its stop-loss on the exchange, pauses new trades until it clears: the autopilot
 * must never add risk while it does not know where it stands.
 */
public interface ExchangeSyncStatus {

  /**
   * Words every problem about a missing stop-loss contains, so an alert never claims there is one.
   */
  String NO_STOP = "no stop-loss on Delta";

  /**
   * The current mismatch of one account, in plain words.
   *
   * @param userId account owner
   * @return the problem, or empty when the account is in sync (or does not trade on an exchange)
   */
  Optional<String> problem(UUID userId);

  /** Only a completed, clean owner reconciliation permits new exchange exposure. */
  default boolean readyForEntry(UUID userId) {
    return false;
  }
}
