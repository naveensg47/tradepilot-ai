package ai.tradepilot.backtest.research.history;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;

/**
 * How much research history is stored for one instrument and candle size.
 *
 * @param symbol instrument
 * @param timeframe candle size
 * @param candles stored candles
 * @param from oldest open time, {@code null} when none
 * @param to newest open time, {@code null} when none
 */
public record HistoryCoverage(
    String symbol, Timeframe timeframe, long candles, Instant from, Instant to) {

  /**
   * Days between the oldest and newest candle.
   *
   * @return whole days, zero when nothing is stored
   */
  public long days() {
    return from == null || to == null ? 0 : java.time.Duration.between(from, to).toDays();
  }
}
