package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port for candles (Repository pattern). */
public interface CandleRepository {

  /**
   * Inserts candles, overwriting existing rows with the same key so exchange data always wins.
   *
   * @param candles candles to store
   * @return number of rows written
   */
  int upsertAll(List<Candle> candles);

  /**
   * Returns the open time of the newest stored candle.
   *
   * @param symbol instrument symbol
   * @param timeframe resolution
   * @return the newest open time, or empty when nothing is stored
   */
  Optional<Instant> findLatestOpenTime(String symbol, Timeframe timeframe);

  /**
   * Loads candles with open time in {@code [from, to)}, oldest first.
   *
   * @param symbol instrument symbol
   * @param timeframe resolution
   * @param from inclusive start
   * @param to exclusive end
   * @return candles in ascending order
   */
  List<Candle> findRange(String symbol, Timeframe timeframe, Instant from, Instant to);
}
