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
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The cost floor on the first target (ADR-0044): Bitcoin with 60 points of round-trip costs and a
 * multiple of 2, so TP1 must be at least 120 points from the entry.
 */
class CostFloorTest {

  private static final BigDecimal ENTRY = new BigDecimal("96000");
  private static final BigDecimal COST = new BigDecimal("60");
  private static final StyleProfile STYLE =
      new StyleProfile(
          "5m",
          3,
          new BigDecimal("1.2"),
          new BigDecimal("0.2"),
          new BigDecimal("0.75"),
          new BigDecimal("2.5"),
          Map.of());

  private final SignalSettings settings = SignalSettings.defaults();
  private final SetupEvaluator evaluator =
      new SetupEvaluator(
          settings,
          new LevelCalculator(settings),
          new PositionSizer(),
          new TargetFloor() {
            @Override
            public BigDecimal firstTargetFloor(String symbol) {
              return COST.multiply(BigDecimal.TWO);
            }

            @Override
            public BigDecimal costPoints(String symbol) {
              return COST;
            }
          });

  @Test
  void aFirstTargetInsideTheCostsMovesOutAndTheSecondFollows() {
    TradeLevels l = levels(plan(Direction.LONG, new AiTradePlan(95600, 96100, 96110, 96600)));

    assertThat(l.target1()).isEqualByComparingTo("96120");
    assertThat(l.target2()).isEqualByComparingTo("96360");
    assertThat(l.target3()).isEqualByComparingTo("96600");
    assertThat(l.stop()).isEqualByComparingTo("95600");
  }

  @Test
  void aFirstTargetBeyondTheFloorIsLeftAlone() {
    TradeLevels l = levels(plan(Direction.LONG, new AiTradePlan(95600, 96300, 96500, 96700)));

    assertThat(l.target1()).isEqualByComparingTo("96300");
    assertThat(l.target2()).isEqualByComparingTo("96500");
  }

  @Test
  void aShortsFirstTargetMovesDown() {
    Evaluation.Accepted short1 =
        (Evaluation.Accepted)
            new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer())
                .evaluateAiPlan(
                    judgement(Direction.SHORT, new AiTradePlan(96500, 95700, 95300, 95100)),
                    ENTRY,
                    400,
                    Fixtures.BTC,
                    STYLE,
                    new BigDecimal("100"));

    Evaluation floored =
        SetupEvaluator.withFloor(
            short1.signal(), new BigDecimal("400"), COST, Fixtures.BTC.tickSize());

    TradeLevels l = ((Evaluation.Accepted) floored).signal().levels();
    assertThat(l.target1()).isEqualByComparingTo("95600");
    assertThat(l.target2()).isEqualByComparingTo("95300");
  }

  @Test
  void aTradeWhoseFurthestTargetCannotPayTheCostsIsSkipped() {
    Evaluation.Accepted plan =
        (Evaluation.Accepted) plan(Direction.LONG, new AiTradePlan(95600, 96300, 96500, 96600));

    Evaluation floored =
        SetupEvaluator.withFloor(plan.signal(), new BigDecimal("700"), COST, BigDecimal.ONE);

    assertThat(floored)
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class,
            r -> {
              assertThat(r.reason()).isEqualTo(SkipReason.TARGET_BELOW_COSTS);
              assertThat(r.detail())
                  .contains("only 600 points away")
                  .contains("at least 700")
                  .contains("costs are about 60 points");
            });
  }

  private Evaluation plan(Direction direction, AiTradePlan own) {
    return evaluator.evaluateAiPlan(
        judgement(direction, own), ENTRY, 400, Fixtures.BTC, STYLE, new BigDecimal("100"));
  }

  private static SetupJudgement judgement(Direction direction, AiTradePlan own) {
    return new SetupJudgement(
        true, direction, SetupType.BREAKOUT, 4, "x", "y", List.of(), null, own);
  }

  private static TradeLevels levels(Evaluation e) {
    assertThat(e).isInstanceOf(Evaluation.Accepted.class);
    return ((Evaluation.Accepted) e).signal().levels();
  }
}
