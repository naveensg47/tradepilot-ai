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
 * The checks on the AI's own plan (ADR-0037): a Scalp-like style with stops 0.75 to 2.5 ATR and a
 * final target of at least 1.2R; ATR 400 on Bitcoin, so stops 300 to 1000 points; TP1 at least 100
 * points.
 */
class AiPlanEvaluationTest {

  private static final BigDecimal ENTRY = new BigDecimal("96000");
  private static final double ATR = 400;
  private static final BigDecimal MIN_FIRST = new BigDecimal("100");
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
      new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer());

  @Test
  void theAisOwnPricesBecomeThePlan() {
    TradeLevels levels =
        accepted(evaluate(Direction.SHORT, 3, new AiTradePlan(96500, 95700, 95300, 95100)));

    assertThat(levels.stop()).isEqualByComparingTo("96500");
    assertThat(levels.target1()).isEqualByComparingTo("95700");
    assertThat(levels.target2()).isEqualByComparingTo("95300");
    assertThat(levels.target3()).isEqualByComparingTo("95100");
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("1.80");
  }

  @Test
  void tightStopIsWidenedToTheNoiseFloor() {
    TradeLevels levels =
        accepted(evaluate(Direction.LONG, 3, new AiTradePlan(95900, 96300, 96600, 96900)));

    assertThat(levels.stop()).isEqualByComparingTo("95700");
  }

  @Test
  void missingTargetsAreFilledFromTheOthers() {
    TradeLevels levels = accepted(evaluate(Direction.LONG, 3, new AiTradePlan(95600, 96500, 0, 0)));

    assertThat(levels.target2()).isEqualByComparingTo("96500");
    assertThat(levels.target3()).isEqualByComparingTo("96500");
  }

  @Test
  void stopOnTheWrongSideIsRejected() {
    assertRejected(
        evaluate(Direction.LONG, 3, new AiTradePlan(96400, 96800, 0, 0)),
        SkipReason.LOW_REWARD_TO_RISK,
        "wrong side");
  }

  @Test
  void stopFurtherThanTheStyleAllowsIsRejected() {
    assertRejected(
        evaluate(Direction.LONG, 3, new AiTradePlan(94500, 98000, 0, 0)),
        SkipReason.LOW_REWARD_TO_RISK,
        "1500 points away");
  }

  @Test
  void firstTargetSmallerThanTheCostsIsRejected() {
    assertRejected(
        evaluate(Direction.LONG, 3, new AiTradePlan(95600, 96050, 0, 96600)),
        SkipReason.LOW_REWARD_TO_RISK,
        "only 50 points");
  }

  @Test
  void finalTargetThatDoesNotPayTheRiskIsRejected() {
    assertRejected(
        evaluate(Direction.LONG, 3, new AiTradePlan(95400, 96300, 96400, 96500)),
        SkipReason.LOW_REWARD_TO_RISK,
        "below 1.2");
  }

  @Test
  void lowConvictionIsRejected() {
    assertRejected(
        evaluate(Direction.LONG, 2, new AiTradePlan(95600, 96500, 0, 0)),
        SkipReason.LOW_CONVICTION,
        "below the minimum");
  }

  @Test
  void tradeWithoutPricesIsNoSetup() {
    SetupJudgement noPrices =
        new SetupJudgement(true, Direction.LONG, SetupType.BREAKOUT, 4, "x", "y", List.of(), null);

    assertRejected(
        evaluator.evaluateAiPlan(noPrices, ENTRY, ATR, Fixtures.BTC, STYLE, MIN_FIRST),
        SkipReason.NO_SETUP,
        "no stop");
  }

  @Test
  void stayingOutIsNoSetupWithTheAisReason() {
    SetupJudgement out =
        new SetupJudgement(
            false, null, SetupType.NONE, 1, "x", "Middle of the range", List.of(), null);

    assertRejected(
        evaluator.evaluateAiPlan(out, ENTRY, ATR, Fixtures.BTC, STYLE, MIN_FIRST),
        SkipReason.NO_SETUP,
        "Middle of the range");
  }

  @Test
  void stopGuardMovesTheStopWhenTheTradeStillPays() {
    SetupEvaluator guarded = withStopAt(95400);

    TradeLevels levels =
        accepted(
            guarded.evaluateAiPlan(
                judgement(Direction.LONG, new AiTradePlan(95600, 96500, 0, 97000)),
                ENTRY,
                ATR,
                Fixtures.BTC,
                STYLE,
                MIN_FIRST));

    assertThat(levels.stop()).isEqualByComparingTo("95400");
    assertThat(levels.target3()).isEqualByComparingTo("97000");
  }

  @Test
  void stopGuardIsIgnoredWhenTheMovedStopWouldPayTooLittle() {
    SetupEvaluator guarded = withStopAt(95100);

    TradeLevels levels =
        accepted(
            guarded.evaluateAiPlan(
                judgement(Direction.LONG, new AiTradePlan(95600, 96500, 0, 97000)),
                ENTRY,
                ATR,
                Fixtures.BTC,
                STYLE,
                MIN_FIRST));

    assertThat(levels.stop()).isEqualByComparingTo("95600");
  }

  /** An evaluator whose stop guard always proposes one stop. */
  private SetupEvaluator withStopAt(double stop) {
    return new SetupEvaluator(
        settings,
        new LevelCalculator(settings),
        new PositionSizer(),
        TargetFloor.NONE,
        (symbol, direction, entry, planned, atr) -> new StopPlacement.Placed(stop, "test"));
  }

  /** A verdict with the AI's own prices. */
  private static SetupJudgement judgement(Direction direction, AiTradePlan plan) {
    return new SetupJudgement(
        true, direction, SetupType.LIQUIDITY_SWEEP, 3, "x", "y", List.of(), null, plan);
  }

  /** Runs the checks on a verdict with the AI's own prices. */
  private Evaluation evaluate(Direction direction, int conviction, AiTradePlan plan) {
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            direction,
            SetupType.LIQUIDITY_SWEEP,
            conviction,
            "x",
            "y",
            List.of(),
            null,
            plan);
    return evaluator.evaluateAiPlan(judgement, ENTRY, ATR, Fixtures.BTC, STYLE, MIN_FIRST);
  }

  /** The accepted plan's levels. */
  private static TradeLevels accepted(Evaluation e) {
    assertThat(e).isInstanceOf(Evaluation.Accepted.class);
    return ((Evaluation.Accepted) e).signal().levels();
  }

  /** Asserts a rejection with a reason and a detail fragment. */
  private static void assertRejected(Evaluation e, SkipReason reason, String detail) {
    assertThat(e)
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class,
            r -> {
              assertThat(r.reason()).isEqualTo(reason);
              assertThat(r.detail()).contains(detail);
            });
  }
}
