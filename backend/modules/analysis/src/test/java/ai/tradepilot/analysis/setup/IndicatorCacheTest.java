package ai.tradepilot.analysis.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.common.strategy.SetupFamily;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Indicators match simple reference calculations and never look ahead. */
class IndicatorCacheTest {

  @Test
  void highestAndLowestCoverOnlyEarlierCandles() {
    Bars bars = randomBars(300, 7);
    IndicatorCache ind = new IndicatorCache(bars);
    double[] hi = ind.highestBefore(20);
    double[] lo = ind.lowestBefore(20);
    for (int i = 20; i < bars.size(); i++) {
      double h = Double.NEGATIVE_INFINITY;
      double l = Double.POSITIVE_INFINITY;
      for (int k = i - 20; k < i; k++) {
        h = Math.max(h, bars.high(k));
        l = Math.min(l, bars.low(k));
      }
      assertThat(hi[i]).isEqualTo(h);
      assertThat(lo[i]).isEqualTo(l);
    }
    assertThat(hi[19]).isNaN();
  }

  @Test
  void emaStartsAtTheSimpleAverageAndRsiStaysInRange() {
    Bars bars = randomBars(200, 3);
    IndicatorCache ind = new IndicatorCache(bars);
    double sum = 0;
    for (int i = 0; i < 10; i++) {
      sum += bars.close(i);
    }
    assertThat(ind.ema(10)[9]).isCloseTo(sum / 10, within(1e-9));
    assertThat(ind.ema(10)[8]).isNaN();
    for (int i = IndicatorCache.PERIOD; i < bars.size(); i++) {
      assertThat(ind.rsi()[i]).isBetween(0.0, 100.0);
      assertThat(ind.atr()[i]).isPositive();
    }
  }

  @Test
  void signalsDoNotChangeWhenFutureCandlesAreAdded() {
    Bars full = randomBars(600, 11);
    Bars cut = randomBars(400, 11);
    for (SetupFamily family : SetupFamily.values()) {
      for (Map<String, Integer> params : SetupRules.grid(family)) {
        byte[] a = SetupRules.signals(family, params, new IndicatorCache(full));
        byte[] b = SetupRules.signals(family, params, new IndicatorCache(cut));
        for (int i = 0; i < 400; i++) {
          assertThat(a[i]).as("%s %s at %d", family, params, i).isEqualTo(b[i]);
        }
      }
    }
  }

  @Test
  void emaCrossFiresOnTheCrossingCandleOnly() {
    double[][] rows = new double[80][];
    for (int i = 0; i < rows.length; i++) {
      double p = i < 40 ? 1000 - i : 960 + (i - 40) * 5;
      rows[i] = TestBars.bar(p, p + 1, p - 1, p);
    }
    byte[] s =
        SetupRules.signals(
            SetupFamily.EMA_CROSS,
            Map.of("fast", 3, "slow", 8),
            new IndicatorCache(TestBars.of(rows)));
    int longs = 0;
    for (byte b : s) {
      longs += b == 1 ? 1 : 0;
    }
    assertThat(longs).isEqualTo(1);
  }

  @Test
  void sweepReclaimFiresWhenARunBelowTheRecentLowClosesBackAbove() {
    double[][] rows = new double[30][];
    for (int i = 0; i < 28; i++) {
      rows[i] = TestBars.bar(1000, 1001, 999, 1000);
    }
    rows[28] = TestBars.bar(999.5, 1000.5, 990, 1000.2); // sweeps 999, closes back above, green
    rows[29] = TestBars.bar(1000, 1001, 985, 986); // breaks down and stays down: no reclaim
    byte[] s =
        SetupRules.signals(
            SetupFamily.SWEEP_RECLAIM,
            Map.of("lookback", 20),
            new IndicatorCache(TestBars.of(rows)));

    assertThat(s[28]).isEqualTo((byte) 1);
    assertThat(s[29]).isZero();
  }

  @Test
  void trendDipNeedsTheTrendAndARecoveringRsi() {
    Bars bars = randomBars(800, 5);
    IndicatorCache ind = new IndicatorCache(bars);
    byte[] s = SetupRules.signals(SetupFamily.TREND_DIP, Map.of("trend", 50, "level", 40), ind);
    double[] ema = ind.ema(50);
    double[] rsi = ind.rsi();
    for (int i = 1; i < s.length; i++) {
      if (s[i] == 1) {
        assertThat(bars.close(i)).isGreaterThan(ema[i]);
        assertThat(rsi[i - 1]).isLessThan(40);
        assertThat(rsi[i]).isGreaterThanOrEqualTo(40);
      } else if (s[i] == -1) {
        assertThat(bars.close(i)).isLessThan(ema[i]);
        assertThat(rsi[i]).isLessThanOrEqualTo(60);
      }
    }
  }

  /** A random walk; the same seed gives the same first candles whatever the length. */
  static Bars randomBars(int n, long seed) {
    Random random = new Random(seed);
    double[][] rows = new double[n][];
    double price = 1000;
    for (int i = 0; i < n; i++) {
      double open = price;
      double close = open + random.nextGaussian() * 5;
      double high = Math.max(open, close) + random.nextDouble() * 3;
      double low = Math.min(open, close) - random.nextDouble() * 3;
      rows[i] = TestBars.bar(open, high, low, close);
      price = close;
    }
    return TestBars.of(rows);
  }
}
