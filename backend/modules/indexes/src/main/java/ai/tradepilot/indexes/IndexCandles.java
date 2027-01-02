package ai.tradepilot.indexes;

import java.time.Instant;
import java.util.List;

/**
 * Port for candles of the indexes and India VIX. Today a free public feed; Kite Connect can take
 * its place later.
 */
public interface IndexCandles {

  /**
   * Recent candles in trading hours.
   *
   * @param feedSymbol symbol of the feed
   * @param interval length of a candle
   * @return candles, oldest first; the newest one may still be moving
   * @throws RuntimeException when the feed cannot be read and nothing is stored
   */
  List<Candle> candles(String feedSymbol, CandleInterval interval);

  /**
   * As many candles as the feed has, for tests on past prices (ADR-0201). Slow: ask rarely.
   *
   * @param feedSymbol symbol of the feed
   * @param interval length of a candle
   * @return candles in trading hours, oldest first
   * @throws RuntimeException when the feed cannot be read
   */
  default List<Candle> longest(String feedSymbol, CandleInterval interval) {
    throw new UnsupportedOperationException("This feed has no long history");
  }

  /**
   * One minute candles of a past period, for replaying a day (ADR-0200). The free feed has them for
   * about a month.
   *
   * @param feedSymbol symbol of the feed
   * @param from start, included
   * @param to end, not included
   * @return candles in trading hours, oldest first; empty when the feed has none
   * @throws RuntimeException when the feed cannot be read
   */
  default List<Candle> past(String feedSymbol, Instant from, Instant to) {
    throw new UnsupportedOperationException("This feed has no past minutes");
  }
}
