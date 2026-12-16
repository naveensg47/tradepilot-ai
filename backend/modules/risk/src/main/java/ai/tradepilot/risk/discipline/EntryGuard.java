package ai.tradepilot.risk.discipline;

import java.util.UUID;

/**
 * Lets a new exchange entry go out only while the account is not killed, and never in the middle of
 * a kill (ADR-0069). Without it, an entry whose pre-trade check passed a moment before the kill
 * switch could reach the exchange after the kill had already cancelled every order.
 */
@FunctionalInterface
public interface EntryGuard {

  /**
   * Runs the entry under the guard.
   *
   * @param userId the account sending the entry
   * @param entry sends the entry
   * @return {@code false} when the account is killed and the entry was not run
   */
  boolean runIfNotKilled(UUID userId, Runnable entry);
}
