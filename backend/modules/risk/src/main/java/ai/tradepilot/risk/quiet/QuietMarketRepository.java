package ai.tradepilot.risk.quiet;

import java.time.Instant;
import java.util.Optional;

/** Port: stores the quiet-market switches (table {@code quiet_market}). */
public interface QuietMarketRepository {

  /**
   * @return the stored switches, or empty when the trader never changed them
   */
  Optional<QuietMarketSettings> find();

  /**
   * Inserts or replaces the switches.
   *
   * @param settings the switches
   * @param at when they changed
   */
  void save(QuietMarketSettings settings, Instant at);
}
