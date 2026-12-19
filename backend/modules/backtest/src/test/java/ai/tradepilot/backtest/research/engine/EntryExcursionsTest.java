package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.*;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.common.domain.Timeframe;
import org.junit.jupiter.api.Test;

class EntryExcursionsTest {
  private final ExitPlan plan = new ExitPlan(8, 10, 0, 2);
  private final CostModel costs = new CostModel(0, 0, 0, 0, 0, 0, 1, FundingRates.NONE);

  private EntryExcursions path(int dir, SimulatedTrade.Exit reason, double high, double low) {
    var bars =
        new Bars(
            "TEST",
            Timeframe.M5,
            new long[] {0, 300, 600},
            new double[] {100, 101, 100},
            new double[] {106, high, 999},
            new double[] {96, low, 1},
            new double[] {101, 100, 100});
    return EntryExcursions.measure(
        bars, new SimulatedTrade(dir, 0, 600, 100, 100, 0, reason, 0), plan, costs);
  }

  @Test
  void bothTriggersKeepStopFirstAndExcludeFutureBars() {
    assertThat(path(1, SimulatedTrade.Exit.STOP, 112, 90))
        .isEqualTo(new EntryExcursions(6, 12, 8, 10, true));
    assertThat(path(1, SimulatedTrade.Exit.STOP, 110, 90).dualHit()).isFalse();
  }

  @Test
  void shortTargetIncludesQueueAndBoundsAdverseMovement() {
    assertThat(path(-1, SimulatedTrade.Exit.TARGET, 107, 87))
        .isEqualTo(new EntryExcursions(11, 13, 6, 7, false));
  }

  @Test
  void timeExitIncludesWholeFinalBar() {
    assertThat(path(-1, SimulatedTrade.Exit.TIME, 107, 91))
        .isEqualTo(new EntryExcursions(9, 9, 7, 7, false));
  }

  @Test
  void noInventedBreakEvenShare() {
    assertThat(EntryExcursions.required(4, 2, -2, 1)).isEqualTo("0.5000000");
    assertThat(EntryExcursions.required(0, 0, -2, 1)).isEmpty();
    assertThat(EntryExcursions.required(1, 2, 1, 1)).isEmpty();
  }
}
