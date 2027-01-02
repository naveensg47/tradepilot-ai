package ai.tradepilot.backtest.pastday;

import java.time.Instant;
import java.util.List;

/**
 * The prices of a past day (ADR-0200).
 *
 * @param zone time zone of the day
 * @param currency currency of the results, {@code USD} or {@code INR}
 * @param opens when trading started
 * @param closes when it ended
 * @param candles 5 minute candles, oldest first
 */
public record DayChart(
    String zone, String currency, Instant opens, Instant closes, List<Bar> candles) {

  /**
   * One 5 minute candle.
   *
   * @param start when it opened
   * @param open first price
   * @param high highest price
   * @param low lowest price
   * @param close last price
   */
  public record Bar(Instant start, double open, double high, double low, double close) {}
}
