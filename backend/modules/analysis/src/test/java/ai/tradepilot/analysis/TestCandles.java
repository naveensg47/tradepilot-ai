package ai.tradepilot.analysis;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntToDoubleFunction;

/** Builds synthetic hourly candle histories with a fixed random seed for repeatable tests. */
public final class TestCandles {

  /** Open time of the first synthetic candle. */
  public static final Instant START = Instant.parse("2026-09-01T00:00:00Z");

  private TestCandles() {}

  /**
   * Builds candles whose close follows {@code path}, with small seeded noise on open, high, low.
   *
   * @param count number of candles
   * @param path close price for each index
   * @param wickPct typical wick size in percent of price
   * @return candles oldest first
   */
  public static List<Candle> fromPath(int count, IntToDoubleFunction path, double wickPct) {
    Random random = new Random(42);
    List<Candle> candles = new ArrayList<>();
    double previousClose = path.applyAsDouble(0);
    for (int i = 0; i < count; i++) {
      double close = path.applyAsDouble(i);
      double open = previousClose;
      double wick = close * wickPct / 100 * (0.5 + random.nextDouble());
      double high = Math.max(open, close) + wick;
      double low = Math.min(open, close) - wick;
      candles.add(candle(i, open, high, low, close));
      previousClose = close;
    }
    return candles;
  }

  /** Builds one candle at position {@code index} of the synthetic history. */
  public static Candle candle(int index, double open, double high, double low, double close) {
    return new Candle(
        "BTCUSD",
        Timeframe.H1,
        START.plus(Timeframe.H1.duration().multipliedBy(index)),
        bd(open),
        bd(high),
        bd(low),
        bd(close),
        bd(1000 + (index % 7) * 50));
  }

  /** Rounds to 2 decimals as a price. */
  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
  }
}
