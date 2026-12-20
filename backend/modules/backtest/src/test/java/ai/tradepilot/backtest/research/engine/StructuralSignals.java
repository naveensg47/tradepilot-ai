package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;

final class StructuralSignals {
  private StructuralSignals() {}

  enum Family {
    CONTINUATION,
    RECLAIM,
    FAILURE
  }

  record Window(double low, double high) {
    boolean contains(double fill) {
      return fill >= low && fill <= high;
    }
  }

  // Express bounds in signed price coordinates, then map back to ordinary prices.
  static Window interval(
      int side, double close, double wick, ExitPlan exit, double cost, double tick) {
    if (Math.abs(side) != 1 || !(tick > 0) || !(cost >= 0)) throw new IllegalArgumentException();
    double anchor = side * close;
    double floor = Math.max(side * wick, anchor - exit.stopPoints());
    double cap =
        Math.min(
            anchor + .25 * exit.targetPoints(), (anchor + exit.targetPoints() + floor) / 2 - cost);
    double low = (Math.floor(Math.nextUp(floor / tick)) + 1) * tick;
    double high = Math.floor(Math.nextUp(cap / tick)) * tick;
    return side == 1 ? new Window(low, high) : new Window(-high, -low);
  }

  static byte[] generate(Bars b, IndicatorCache cache, Family family) {
    int n =
        switch (family) {
          case CONTINUATION -> 12;
          case RECLAIM -> 48;
          case FAILURE -> 20;
        };
    var hi = cache.highestBefore(n);
    var lo = cache.lowestBefore(n);
    byte[] signals = new byte[b.size()];
    for (int i = 48; i < b.size(); i++) {
      double c = b.close(i), p = b.close(i - 1), o = b.open(i);
      boolean up = false, down = false;
      switch (family) {
        case CONTINUATION -> {
          boolean inside = b.high(i - 1) <= b.high(i - 2) && b.low(i - 1) >= b.low(i - 2);
          up = inside && c > hi[i] && p > b.close(i - 13);
          down = inside && c < lo[i] && p < b.close(i - 13);
        }
        case RECLAIM -> {
          double mid = (b.high(i) + b.low(i)) / 2;
          up = b.low(i) < lo[i] && b.high(i) <= hi[i] && c > lo[i] && c > mid && c > o;
          down = b.high(i) > hi[i] && b.low(i) >= lo[i] && c < hi[i] && c < mid && c < o;
        }
        case FAILURE -> {
          boolean back = c > lo[i - 1] && c < hi[i - 1];
          up = back && p < lo[i - 1] && c > o;
          down = back && p > hi[i - 1] && c < o;
        }
      }
      signals[i] = (byte) (up ? 1 : down ? -1 : 0);
    }
    return signals;
  }
}
