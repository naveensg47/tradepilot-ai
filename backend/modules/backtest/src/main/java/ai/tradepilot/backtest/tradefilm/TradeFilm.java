package ai.tradepilot.backtest.tradefilm;

import java.time.Instant;
import java.util.List;

/**
 * A finished trade ready to be played back.
 *
 * @param from where the film starts; earlier candles are only the background
 * @param candleSeconds length of a candle
 * @param candles oldest first, in the prices of the trade; empty when none are stored any more
 * @param steps what was thought and done, oldest first
 * @param note what the viewer should know about the prices, or {@code null}
 */
public record TradeFilm(
    Instant from, long candleSeconds, List<Bar> candles, List<FilmStep> steps, String note) {

  /**
   * One candle.
   *
   * @param time open time, seconds since 1970
   * @param open open
   * @param high high
   * @param low low
   * @param close close
   */
  public record Bar(long time, double open, double high, double low, double close) {}
}
