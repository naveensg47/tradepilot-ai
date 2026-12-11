package ai.tradepilot.signal.filter;

/**
 * The trend on one bigger candle size, with the numbers it was read from so the decision can be
 * explained later (ADR-0033).
 *
 * @param timeframe candle size code, for example {@code 4h}
 * @param trend which way it goes
 * @param close close of the newest closed candle of that size, 0 when too few candles
 * @param fastEma fast moving average (EMA 20 by default), 0 when too few candles
 * @param slowEma slow moving average (EMA 50 by default), 0 when too few candles
 * @param candles closed candles the reading used
 */
public record FrameTrend(
    String timeframe, Trend trend, double close, double fastEma, double slowEma, int candles) {

  /**
   * One line for logs and skip details, for example {@code 4h up}.
   *
   * @return the line
   */
  public String plain() {
    return timeframe + " " + trend.plain();
  }
}
