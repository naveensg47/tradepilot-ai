package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.util.List;
import java.util.Objects;

/**
 * Candles as plain arrays of {@code double}, for the strategy search (ADR-0030).
 *
 * <p>The search runs thousands of replays over up to two years of candles, so it works on primitive
 * arrays instead of {@code BigDecimal} candle objects: about a hundred times faster. Money is still
 * never stored as {@code double}; only research results in R come out of these arrays.
 */
public final class Bars {

  private final String symbol;
  private final Timeframe timeframe;
  private final long[] openTime;
  private final double[] open;
  private final double[] high;
  private final double[] low;
  private final double[] close;

  /**
   * @param symbol instrument
   * @param timeframe candle size
   * @param openTime open times, epoch seconds, ascending
   * @param open opens
   * @param high highs
   * @param low lows
   * @param close closes
   */
  public Bars(
      String symbol,
      Timeframe timeframe,
      long[] openTime,
      double[] open,
      double[] high,
      double[] low,
      double[] close) {
    this.symbol = Objects.requireNonNull(symbol, "symbol");
    this.timeframe = Objects.requireNonNull(timeframe, "timeframe");
    int n = openTime.length;
    if (open.length != n || high.length != n || low.length != n || close.length != n) {
      throw new IllegalArgumentException("All price arrays must have the same length");
    }
    this.openTime = openTime;
    this.open = open;
    this.high = high;
    this.low = low;
    this.close = close;
  }

  /**
   * Converts stored candles.
   *
   * @param symbol instrument
   * @param timeframe candle size
   * @param candles candles, oldest first
   * @return the arrays
   */
  public static Bars of(String symbol, Timeframe timeframe, List<Candle> candles) {
    int n = candles.size();
    long[] t = new long[n];
    double[] o = new double[n];
    double[] h = new double[n];
    double[] l = new double[n];
    double[] c = new double[n];
    for (int i = 0; i < n; i++) {
      Candle candle = candles.get(i);
      t[i] = candle.openTime().getEpochSecond();
      o[i] = candle.open().doubleValue();
      h[i] = candle.high().doubleValue();
      l[i] = candle.low().doubleValue();
      c[i] = candle.close().doubleValue();
    }
    return new Bars(symbol, timeframe, t, o, h, l, c);
  }

  /** Instrument symbol. */
  public String symbol() {
    return symbol;
  }

  /** Candle size. */
  public Timeframe timeframe() {
    return timeframe;
  }

  /** Number of candles. */
  public int size() {
    return openTime.length;
  }

  /** Open time of candle {@code i}, epoch seconds. */
  public long openTime(int i) {
    return openTime[i];
  }

  /** Close time of candle {@code i}, epoch seconds. */
  public long closeTime(int i) {
    return openTime[i] + timeframe.duration().toSeconds();
  }

  /** Open of candle {@code i}. */
  public double open(int i) {
    return open[i];
  }

  /** High of candle {@code i}. */
  public double high(int i) {
    return high[i];
  }

  /** Low of candle {@code i}. */
  public double low(int i) {
    return low[i];
  }

  /** Close of candle {@code i}. */
  public double close(int i) {
    return close[i];
  }

  /**
   * Index of the first candle opening at or after a time.
   *
   * @param epochSecond time
   * @return index, or {@link #size()} when every candle opens earlier
   */
  public int indexAtOrAfter(long epochSecond) {
    int lo = 0;
    int hi = openTime.length;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (openTime[mid] < epochSecond) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }
}
