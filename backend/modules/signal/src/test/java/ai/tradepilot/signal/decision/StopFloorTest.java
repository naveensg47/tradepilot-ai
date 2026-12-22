package ai.tradepilot.signal.decision;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The stop never sits closer than the floor (ADR-0118). Trade 65 (2026-12-22) had a Bitcoin stop 79
 * points away with about 63 points of costs.
 */
class StopFloorTest {

  private static final BigDecimal ENTRY = new BigDecimal("44600");
  private static final StyleProfile SCALP =
      new StyleProfile(
          "5m",
          3,
          new BigDecimal("1.2"),
          new BigDecimal("0.2"),
          new BigDecimal("0.75"),
          new BigDecimal("2.5"),
          Map.of());

  private final SetupEvaluator evaluator = evaluator();

  @Test
  void aStopInsideTheCostFloorIsWidenedAndTheSizeShrinks() {
    AiTradePlan tight = new AiTradePlan(44680, 44440, 44370, 44300);

    TradeSignal before =
        accepted(plain().evaluateAiPlan(sell(tight), ENTRY, 100, Fixtures.BTC, SCALP, null));
    TradeSignal after =
        accepted(evaluator.evaluateAiPlan(sell(tight), ENTRY, 100, Fixtures.BTC, SCALP, null));

    assertThat(before.levels().stop()).isEqualByComparingTo("44680");
    assertThat(after.levels().stop()).isEqualByComparingTo("44789");
    assertThat(after.levels().target3()).isEqualByComparingTo("44300");
    assertThat(after.size().contracts()).isLessThan(before.size().contracts());
  }

  @Test
  void aWiderStopIsLeftAlone() {
    AiTradePlan wide = new AiTradePlan(44820, 44400, 44250, 44100);

    assertThat(
            accepted(evaluator.evaluateAiPlan(sell(wide), ENTRY, 100, Fixtures.BTC, SCALP, null))
                .levels()
                .stop())
        .isEqualByComparingTo("44820");
  }

  @Test
  void aTargetThatDoesNotPayTheWiderStopIsSkipped() {
    AiTradePlan small = new AiTradePlan(44680, 44500, 44480, 44450);

    assertThat(evaluator.evaluateAiPlan(sell(small), ENTRY, 100, Fixtures.BTC, SCALP, null))
        .isInstanceOf(Evaluation.Rejected.class);
  }

  @Test
  void inAQuietMarketTheFloorIsAlsoTheWidestStop() {
    AiTradePlan plan = new AiTradePlan(44680, 44440, 44370, 44300);

    TradeSignal signal =
        accepted(evaluator.evaluateAiPlan(sell(plan), ENTRY, 60, Fixtures.BTC, SCALP, null));

    assertThat(signal.levels().stop()).isEqualByComparingTo("44789");
  }

  private static SetupEvaluator evaluator() {
    SetupEvaluator e = plain();
    e.useStopFloor((symbol, entry) -> new BigDecimal("189"));
    return e;
  }

  private static SetupEvaluator plain() {
    SignalSettings settings = SignalSettings.defaults();
    return new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer());
  }

  private static SetupJudgement sell(AiTradePlan plan) {
    return new SetupJudgement(
        true, Direction.SHORT, SetupType.BREAK_RETEST, 3, "x", "y", List.of(), null, plan);
  }

  private static TradeSignal accepted(Evaluation e) {
    assertThat(e).isInstanceOf(Evaluation.Accepted.class);
    return ((Evaluation.Accepted) e).signal();
  }
}
