package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.common.domain.Timeframe;
import org.junit.jupiter.api.Test;

class ContextPathsTest {
  final double[] open = new double[80],
      close = new double[80],
      high = new double[80],
      low = new double[80];

  Bars bars() {
    long[] times = new long[80];
    for (int i = 0; i < 80; i++) times[i] = i * 300L;
    return new Bars("TEST", Timeframe.M5, times, open, high, low, close);
  }

  @Test
  void ignoresUnfinishedHoursAndQuarters() {
    for (int i = 0; i < 80; i++) {
      open[i] = 100;
      close[i] = 101;
      low[i] = 100;
      high[i] = 101 + i / 12;
    }
    high[72] = 900;
    close[73] = 10;
    assertThat(ContextPaths.capacity(bars(), 74)).isEqualTo(3.5);
    assertThat(ContextPaths.capacity(bars(), 71)).isNaN();
    assertThat(ContextPaths.agrees(bars(), 74, 12, 1)).isTrue();
    assertThat(ContextPaths.agrees(bars(), 74, 3, 1)).isTrue();
    close[74] = 98;
    assertThat(ContextPaths.agrees(bars(), 75, 3, -1)).isTrue();
  }

  @Test
  void exitsOnlyAfterBreakAndPreservesGapAndFinalBar() {
    for (int d : new int[] {1, -1}) {
      low[0] = 98;
      high[0] = 102;
      close[1] = 100 - 3 * d;
      open[2] = 100 - 4 * d;
      var plan = new ExitPlan(8, 10, 0, 12);
      var cost = new CostModel(0, 0, 0, 1);
      var t = new SimulatedTrade(d, 300, 900, 100, 110, 1, SimulatedTrade.Exit.TARGET, 0);
      assertThat(ContextPaths.structural(bars(), 1, t, plan, cost)).hasValue(-5.0 / 8);
      open[2] = 100 - 8 * d;
      assertThat(ContextPaths.structural(bars(), 1, t, plan, cost)).isEmpty();
      open[2] = 100;
      close[1] = 100 - 2 * d;
      close[2] = 100 - 3 * d;
      assertThat(ContextPaths.structural(bars(), 1, t, plan, cost)).isEmpty();
    }
  }
}
