package ai.tradepilot.signal.multiday;

import java.time.Instant;
import java.util.Optional;

/** The trader's switch and the facts about trades the multi-day rule needs. */
public interface MultiDayRepository {

  /**
   * The trader's switch.
   *
   * @return on or off, or empty when it was never changed
   */
  Optional<Boolean> findEnabled();

  /**
   * Stores the switch.
   *
   * @param enabled whether new trades may start
   * @param at when it was changed
   */
  void saveEnabled(boolean enabled, Instant at);

  /**
   * Whether any trade, of the AI or of this rule, is running or waiting on a market. The sideways
   * trial's trade does not count: it is closed when another trade is ready (ADR-0173).
   *
   * @param symbol instrument
   * @return {@code true} while the market is taken
   */
  boolean marketTaken(String symbol);

  /**
   * How many multi-day trades are running or waiting for their entry.
   *
   * @return the count over all instruments
   */
  int open();

  /**
   * When the newest finished multi-day trade of a market ended.
   *
   * @param symbol instrument
   * @return the time, or empty when there was none
   */
  Optional<Instant> lastClosed(String symbol);

  /**
   * When the rule last sent a trade of a market to the safety checks, whatever became of it.
   *
   * @param symbol instrument
   * @return the time, or empty when it never did
   */
  Optional<Instant> lastSignal(String symbol);
}
