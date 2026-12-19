package ai.tradepilot.backtest.research.engine;

import static ai.tradepilot.analysis.setup.TestBars.bar;
import static ai.tradepilot.analysis.setup.TestBars.flat;
import static org.assertj.core.api.Assertions.*;

import ai.tradepilot.analysis.setup.TestBars;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MatchedControlsTest {
  private EntryDelayStudy study(int high, int low) {
    var bars = TestBars.of(flat(1000), bar(1000, high, low, 1000), flat(1000));
    return new EntryDelayStudy(
        bars,
        new double[3],
        new ExitPlan(8, 10, 0, 2),
        new CostModel(.001, .002, 0, 0, 0, 0, 1, FundingRates.NONE),
        new TradingRules(4, 1, 2, 3600, ZoneOffset.UTC, false));
  }

  @Test
  void bothDirectionsPayWeightedFeesAndRequireTradeThrough() {
    for (int dir : new int[] {-1, 1}) {
      var original = study(1006, 994);
      var time = original.bars().openTime(1);
      var t = original.replay(time, dir).orElseThrow();
      var leg = MatchedControls.earlyLeg(original).replay(time, dir).orElseThrow();
      assertThat(leg.reason()).isEqualTo(SimulatedTrade.Exit.TARGET);
      double fees = 2 + (1000 + 5 * dir) * .001 / 2 + 1;
      assertThat(MatchedControls.split(t, leg)).isCloseTo((2.5 - fees) / 8, within(1e-10));
      var touch = MatchedControls.earlyLeg(study(1005, 995)).replay(time, dir).orElseThrow();
      assertThat(touch.reason()).isEqualTo(SimulatedTrade.Exit.TIME);
      assertThatThrownBy(() -> MatchedControls.split(t, original.replay(time, -dir).orElseThrow()))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void stopDominatesBothExitsOnAmbiguousBar() {
    var study = study(1012, 990);
    long time = study.bars().openTime(1);
    var t = study.replay(time, 1).orElseThrow();
    var leg = MatchedControls.earlyLeg(study).replay(time, 1).orElseThrow();
    assertThat(leg.reason()).isEqualTo(SimulatedTrade.Exit.STOP);
    assertThat(MatchedControls.split(t, leg)).isEqualTo(t.r());
  }
}
