package ai.tradepilot.signal.pipeline;

import java.time.Instant;
import java.util.Optional;

/** Stores the trader's weekend-pause switch (table {@code weekend_pause}, ADR-0048). */
public interface WeekendPauseRepository {

  /**
   * The stored switch.
   *
   * @return on or off, or empty when never changed
   */
  Optional<Boolean> find();

  /**
   * Stores the switch.
   *
   * @param enabled on or off
   * @param at now
   */
  void save(boolean enabled, Instant at);
}
