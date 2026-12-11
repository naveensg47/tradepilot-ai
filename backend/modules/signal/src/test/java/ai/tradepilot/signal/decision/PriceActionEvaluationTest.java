package ai.tradepilot.signal.decision;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.analysis.priceaction.PriceActionSetupKind;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The rules for price action candidates (ADR-0035), with the default settings: stop 1 to 3 ATR,
 * reward at least 1.5R, largest 3R; ATR 400 and a 200-point first target on Bitcoin.
 */
class PriceActionEvaluationTest {

  private static final BigDecimal ENTRY = new BigDecimal("96000");
  private static final BigDecimal POINTS = new BigDecimal("200");
  private static final double ATR = 400;

  private final SignalSettings settings = SignalSettings.defaults();
  private final SetupEvaluator evaluator =
      new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer());

  @Test
  void sweepWithRoomTradesToTheNextLevel() {
    TradeLevels levels = accepted(evaluate(sweep(95500, 97500), agree(Direction.LONG)));

    assertThat(levels.stop()).isEqualByComparingTo("95500");
    assertThat(levels.target1()).isEqualByComparingTo("96200");
    assertThat(levels.target3()).isEqualByComparingTo("97500");
    assertThat(levels.target2()).isEqualByComparingTo("96850");
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("3.00");
  }

  @Test
  void tightStopIsWidenedToTheNoiseFloor() {
    TradeLevels levels = accepted(evaluate(sweep(95900, 0), agree(Direction.LONG)));

    assertThat(levels.stop()).isEqualByComparingTo("95600");
    // Open ground: the final target is the 3R cap.
    assertThat(levels.target3()).isEqualByComparingTo("97200");
  }

  @Test
  void levelBeforeTheFirstTargetIsSkipped() {
    Evaluation result = evaluate(sweep(95500, 96100), agree(Direction.LONG));

    assertThat(result)
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class,
            r -> {
              assertThat(r.reason()).isEqualTo(SkipReason.LOW_REWARD_TO_RISK);
              assertThat(r.detail()).contains("next level 96100");
            });
  }

  @Test
  void levelALittleShortOfTheFirstTargetBecomesTheFirstTarget() {
    // ATR 100: stop 100 away, the level 150 away is 75% of the 200-point target.
    Evaluation result =
        evaluator.evaluatePriceAction(
            agree(Direction.LONG), sweep(95900, 96150), ENTRY, 100, Fixtures.BTC, POINTS);

    TradeLevels levels = accepted(result);
    assertThat(levels.target1()).isEqualByComparingTo("96150");
    assertThat(levels.target3()).isEqualByComparingTo("96150");
    assertThat(levels.rewardToRisk()).isEqualByComparingTo("1.50");
  }

  @Test
  void stopFurtherThanTheStyleAllowsIsSkipped() {
    Evaluation result = evaluate(sweep(94000, 99000), agree(Direction.LONG));

    assertThat(result)
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class, r -> assertThat(r.detail()).contains("2000 points away"));
  }

  @Test
  void aiSeeingTheOtherWayIsNoSetup() {
    Evaluation result = evaluate(sweep(95500, 97500), agree(Direction.SHORT));

    assertThat(result)
        .isInstanceOfSatisfying(
            Evaluation.Rejected.class, r -> assertThat(r.reason()).isEqualTo(SkipReason.NO_SETUP));
  }

  @Test
  void shortUsesTheMirrorImage() {
    PriceActionSetup setup =
        new PriceActionSetup(
            Direction.SHORT, PriceActionSetupKind.BREAK_RETEST, 96500, 95000, false, "Retest");
    TradeLevels levels = accepted(evaluate(DetectedSetup.of(setup), agree(Direction.SHORT)));

    assertThat(levels.stop()).isEqualByComparingTo("96500");
    assertThat(levels.target1()).isEqualByComparingTo("95800");
    assertThat(levels.target3()).isEqualByComparingTo("95000");
  }

  /** A long sweep candidate; {@code target} 0 means open ground. */
  private static DetectedSetup sweep(double stop, double target) {
    DetectedSetup idea =
        DetectedSetup.of(
            new PriceActionSetup(
                Direction.LONG, PriceActionSetupKind.LIQUIDITY_SWEEP, stop, target, true, "Sweep"));
    assertThat(idea.setupType()).isEqualTo(SetupType.LIQUIDITY_SWEEP);
    return idea;
  }

  /** The AI agreeing in a direction at conviction 3. */
  private static SetupJudgement agree(Direction direction) {
    return new SetupJudgement(
        true, direction, SetupType.LIQUIDITY_SWEEP, 3, "s", "ok", List.of(), null);
  }

  /** Runs the rules. */
  private Evaluation evaluate(DetectedSetup idea, SetupJudgement judgement) {
    return evaluator.evaluatePriceAction(judgement, idea, ENTRY, ATR, Fixtures.BTC, POINTS);
  }

  /** The accepted plan's levels. */
  private static TradeLevels accepted(Evaluation e) {
    assertThat(e).isInstanceOf(Evaluation.Accepted.class);
    return ((Evaluation.Accepted) e).signal().levels();
  }
}
