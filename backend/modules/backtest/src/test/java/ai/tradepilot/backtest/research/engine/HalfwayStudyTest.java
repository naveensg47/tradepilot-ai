package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class HalfwayStudyTest {
  @Test
  void preservesDistancesAndHorizon() {
    for (var fixed : List.of(new ExitPlan(8, 10, 0, 12), new ExitPlan(150, 200, 0, 12))) {
      var plan = HalfwayStudy.protect(fixed);
      assertThat(plan.stopPoints() * plan.breakEvenAtR()).isEqualTo(fixed.targetPoints() / 2);
      assertThat(plan.targetPoints()).isEqualTo(fixed.targetPoints());
      assertThat(plan.timeStopBars()).isEqualTo(12);
      assertThatThrownBy(() -> HalfwayStudy.protect(plan))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void matchesDirectionAndTimeAndCountsCostsOnAdditionalTrades() {
    var target = new SimulatedTrade(1, 100, 200, 100, 110, 1, SimulatedTrade.Exit.TARGET, .1);
    var early = new SimulatedTrade(1, 100, 150, 100, 100, -.1, SimulatedTrade.Exit.BREAK_EVEN, .1);
    var opposite =
        new SimulatedTrade(-1, 300, 450, 100, 100, -.1, SimulatedTrade.Exit.BREAK_EVEN, .1);
    var original = new SimulatedTrade(1, 300, 500, 100, 110, 1, SimulatedTrade.Exit.TARGET, .1);
    assertThat(HalfwayStudy.changes(List.of(target, original), List.of(early, opposite)))
        .isEqualTo(new HalfwayStudy.Changes(1, 1, 0, 2, -.2));
  }
}
