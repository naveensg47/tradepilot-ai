package ai.tradepilot.backtest.research.history;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Storage of research candles and of how far back the backfill has asked (ADR-0030). */
public interface ResearchCandleRepository {

  /**
   * Inserts or overwrites candles.
   *
   * @param candles candles
   * @param source where they came from
   * @return rows written
   */
  int upsertAll(List<Candle> candles, String source);

  /**
   * Loads candles with open time in {@code [from, to)}, oldest first.
   *
   * @param symbol instrument
   * @param timeframe candle size
   * @param from inclusive start
   * @param to exclusive end
   * @return candles
   */
  List<Candle> findRange(String symbol, Timeframe timeframe, Instant from, Instant to);

  /**
   * What is stored for one series.
   *
   * @param symbol instrument
   * @param timeframe candle size
   * @return coverage (count zero and times empty when nothing is stored)
   */
  HistoryCoverage coverage(String symbol, Timeframe timeframe);

  /**
   * The oldest open time the backfill has already asked the source for.
   *
   * @param symbol instrument
   * @param timeframe candle size
   * @return that time, or empty before the first backfill
   */
  Optional<Instant> requestedFrom(String symbol, Timeframe timeframe);

  /**
   * Records how far back the backfill has asked.
   *
   * @param symbol instrument
   * @param timeframe candle size
   * @param requestedFrom oldest open time asked for
   * @param syncedAt when
   */
  void markRequested(String symbol, Timeframe timeframe, Instant requestedFrom, Instant syncedAt);
}
