package ai.tradepilot.indexes;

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
}
