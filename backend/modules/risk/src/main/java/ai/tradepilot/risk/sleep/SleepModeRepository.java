package ai.tradepilot.risk.sleep;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Port: stores each account's sleep set-up (table {@code sleep_mode}). */
public interface SleepModeRepository {

  /**
   * @param userId account owner
   * @return the stored set-up, or empty when the account never set one
   */
  Optional<SleepSettings> find(UUID userId);

  /**
   * Inserts or replaces the set-up. The committed end is never lowered here: the stored value is
   * kept when it is later than the one given.
   *
   * @param userId account owner
   * @param settings the set-up
   * @param at when it changed
   */
  void save(UUID userId, SleepSettings settings, Instant at);

  /**
   * Fixes the end of the sleep in progress; only ever moves it later.
   *
   * @param userId account owner
   * @param until the end
   * @param at when
   */
  void commit(UUID userId, Instant until, Instant at);
}
