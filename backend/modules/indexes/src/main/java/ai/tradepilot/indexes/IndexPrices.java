package ai.tradepilot.indexes;

import java.util.List;

/**
 * Port for daily index prices. Today a free public feed; Kite Connect can take its place later
 * without a change to the rule.
 */
public interface IndexPrices {

  /**
   * The last year of daily prices, today's unfinished day included.
   *
   * @param feedSymbol symbol of the feed
   * @return days, oldest first, one entry per day
   * @throws RuntimeException when the feed cannot be read
   */
  List<DayBar> days(String feedSymbol);
}
