package ai.tradepilot.backtest.research.engine;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Indicators over one {@link Bars} series, each computed once and kept (ADR-0030). Every value at
 * index {@code i} uses candles up to and including {@code i} only, so a rule reading index {@code
 * i} never sees the future. Values before an indicator has enough candles are {@code NaN}.
 */
public final class IndicatorCache {

  /** ATR and RSI period used by every setup family. */
  public static final int PERIOD = 14;

  private final Bars bars;
  private final Map<Integer, double[]> emas = new HashMap<>();
  private final Map<Integer, double[]> highest = new HashMap<>();
  private final Map<Integer, double[]> lowest = new HashMap<>();
  private double[] atr;
  private double[] rsi;

  /**
   * @param bars the candles
   */
  public IndicatorCache(Bars bars) {
    this.bars = bars;
  }

  /** The candles. */
  public Bars bars() {
    return bars;
  }

  /**
   * Exponential moving average of closes, seeded with the simple average of the first {@code
   * period} closes.
   *
   * @param period length
   * @return values by index
   */
  public double[] ema(int period) {
    return emas.computeIfAbsent(period, this::computeEma);
  }

  /**
   * Wilder's average true range over {@link #PERIOD} candles.
   *
   * @return values by index
   */
  public double[] atr() {
    if (atr == null) {
      atr = computeAtr();
    }
    return atr;
  }

  /**
   * Wilder's RSI over {@link #PERIOD} candles.
   *
   * @return values by index, 0-100
   */
  public double[] rsi() {
    if (rsi == null) {
      rsi = computeRsi();
    }
    return rsi;
  }

  /**
   * Highest high of the {@code n} candles before {@code i} (not including {@code i}), so a close
   * above it is a breakout.
   *
   * @param n look-back
   * @return values by index
   */
  public double[] highestBefore(int n) {
    return highest.computeIfAbsent(n, k -> extremeBefore(k, true));
  }

  /**
   * Lowest low of the {@code n} candles before {@code i} (not including {@code i}).
   *
   * @param n look-back
   * @return values by index
   */
  public double[] lowestBefore(int n) {
    return lowest.computeIfAbsent(n, k -> extremeBefore(k, false));
  }

  private double[] computeEma(int period) {
    int n = bars.size();
    double[] out = nans(n);
    if (n < period) {
      return out;
    }
    double sum = 0;
    for (int i = 0; i < period; i++) {
      sum += bars.close(i);
    }
    double k = 2.0 / (period + 1);
    double value = sum / period;
    out[period - 1] = value;
    for (int i = period; i < n; i++) {
      value = bars.close(i) * k + value * (1 - k);
      out[i] = value;
    }
    return out;
  }

  private double[] computeAtr() {
    int n = bars.size();
    double[] out = nans(n);
    if (n <= PERIOD) {
      return out;
    }
    double sum = 0;
    for (int i = 1; i <= PERIOD; i++) {
      sum += trueRange(i);
    }
    double value = sum / PERIOD;
    out[PERIOD] = value;
    for (int i = PERIOD + 1; i < n; i++) {
      value = (value * (PERIOD - 1) + trueRange(i)) / PERIOD;
      out[i] = value;
    }
    return out;
  }

  private double trueRange(int i) {
    double prevClose = bars.close(i - 1);
    return Math.max(
        bars.high(i) - bars.low(i),
        Math.max(Math.abs(bars.high(i) - prevClose), Math.abs(bars.low(i) - prevClose)));
  }

  private double[] computeRsi() {
    int n = bars.size();
    double[] out = nans(n);
    if (n <= PERIOD) {
      return out;
    }
    double gain = 0;
    double loss = 0;
    for (int i = 1; i <= PERIOD; i++) {
      double change = bars.close(i) - bars.close(i - 1);
      gain += Math.max(change, 0);
      loss += Math.max(-change, 0);
    }
    gain /= PERIOD;
    loss /= PERIOD;
    out[PERIOD] = rsiOf(gain, loss);
    for (int i = PERIOD + 1; i < n; i++) {
      double change = bars.close(i) - bars.close(i - 1);
      gain = (gain * (PERIOD - 1) + Math.max(change, 0)) / PERIOD;
      loss = (loss * (PERIOD - 1) + Math.max(-change, 0)) / PERIOD;
      out[i] = rsiOf(gain, loss);
    }
    return out;
  }

  private static double rsiOf(double gain, double loss) {
    if (loss == 0) {
      return gain == 0 ? 50 : 100;
    }
    return 100 - 100 / (1 + gain / loss);
  }

  /** Sliding max/min over the previous {@code n} candles with a monotonic queue: O(size). */
  private double[] extremeBefore(int n, boolean max) {
    int size = bars.size();
    double[] out = nans(size);
    int[] queue = new int[size];
    int head = 0;
    int tail = 0;
    for (int i = 0; i < size; i++) {
      // The window for i is candles [i - n, i - 1]; drop indices that fell out of it.
      while (tail > head && queue[head] < i - n) {
        head++;
      }
      if (i >= n) {
        out[i] = value(queue[head], max);
      }
      double v = value(i, max);
      while (tail > head && dominated(value(queue[tail - 1], max), v, max)) {
        tail--;
      }
      queue[tail++] = i;
    }
    return out;
  }

  /** Can an older value never be the extreme again once {@code newer} arrived? */
  private static boolean dominated(double older, double newer, boolean max) {
    return max ? older <= newer : older >= newer;
  }

  private double value(int i, boolean max) {
    return max ? bars.high(i) : bars.low(i);
  }

  private static double[] nans(int n) {
    double[] out = new double[n];
    Arrays.fill(out, Double.NaN);
    return out;
  }
}
