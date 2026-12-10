package ai.tradepilot.analysis.setup;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;

/** Builds hand-made bars for research tests: one candle per row of {open, high, low, close}. */
public final class TestBars {

  /** A Tuesday, so weekend rules stay out of the way. */
  public static final long START = Instant.parse("2026-11-03T00:00:00Z").getEpochSecond();

  private TestBars() {}

  /** 15-minute bars from rows of {open, high, low, close}. */
  public static Bars of(double[]... rows) {
    return ofAt(START, rows);
  }

  /** 15-minute bars starting at a given time. */
  public static Bars ofAt(long start, double[]... rows) {
    int n = rows.length;
    long[] t = new long[n];
    double[] o = new double[n];
    double[] h = new double[n];
    double[] l = new double[n];
    double[] c = new double[n];
    for (int i = 0; i < n; i++) {
      t[i] = start + i * 900L;
      o[i] = rows[i][0];
      h[i] = rows[i][1];
      l[i] = rows[i][2];
      c[i] = rows[i][3];
    }
    return new Bars("BTCUSD", Timeframe.M15, t, o, h, l, c);
  }

  /** A flat candle at a price. */
  public static double[] flat(double price) {
    return new double[] {price, price, price, price};
  }

  /** One candle. */
  public static double[] bar(double open, double high, double low, double close) {
    return new double[] {open, high, low, close};
  }
}
