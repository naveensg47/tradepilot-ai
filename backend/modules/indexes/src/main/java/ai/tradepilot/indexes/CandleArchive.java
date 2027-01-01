package ai.tradepilot.indexes;

import java.util.List;

/** Stored index candles of days that are over; the free feed forgets short ones after 60 days. */
public interface CandleArchive {

  /**
   * Every stored candle of one kind.
   *
   * @param feedSymbol symbol of the feed
   * @param interval length of a candle
   * @return oldest first
   */
  List<Candle> load(String feedSymbol, CandleInterval interval);

  /**
   * Stores candles; known ones stay as they are.
   *
   * @param feedSymbol symbol of the feed
   * @param interval length of a candle
   * @param candles candles of days that are over
   */
  void keep(String feedSymbol, CandleInterval interval, List<Candle> candles);
}
