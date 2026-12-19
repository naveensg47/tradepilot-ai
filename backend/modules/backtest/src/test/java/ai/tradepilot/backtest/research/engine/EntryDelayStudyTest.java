package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.*;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.common.domain.Timeframe;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class EntryDelayStudyTest {
  private EntryDelayStudy study(long start, boolean closed) {
    var prices = new double[] {100, 101, 102, 103};
    var bars =
        new Bars(
            "TEST",
            Timeframe.M5,
            new long[] {start, start + 300, start + 600, start + 900},
            prices,
            prices,
            prices,
            prices);
    return new EntryDelayStudy(
        bars,
        new double[4],
        new ExitPlan(10, 10, 0, 2),
        new CostModel(0, 0, 0, 0),
        new TradingRules(4, 1, 2, 3600, ZoneOffset.UTC, closed));
  }

  @Test
  void shiftsOpenAndExitForEitherDirection() {
    var study = study(0, false);
    for (int direction : new int[] {1, -1}) {
      var t = study.replay(600, direction).orElseThrow();
      assertThat(t.entryPrice()).isEqualTo(102);
      assertThat(t.exitTime()).isEqualTo(1200);
      assertThat(t.r()).isEqualTo(direction * .1);
    }
  }

  @Test
  void separatesTruncatedTradeFromUnavailableEntry() {
    var study = study(0, false);
    assertThat(study.replay(900, 1).orElseThrow().reason())
        .isEqualTo(SimulatedTrade.Exit.END_OF_DATA);
    assertThat(study.replay(1200, 1)).isEmpty();
    assertThatThrownBy(() -> study.replay(601, 1)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void marketClosureStillApplies() {
    assertThat(study(2 * 86400, true).replay(2 * 86400 + 300, 1)).isEmpty();
  }
}
