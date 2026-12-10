package ai.tradepilot.signal.decision;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.levels.LevelCalculator;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the rules that turn a verdict into a signal or a skip. */
class SetupEvaluatorTest {

  private static final BigDecimal ENTRY = new BigDecimal("96000");
  private final SignalSettings settings = SignalSettings.defaults();
  private final SetupEvaluator evaluator =
      new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer());

  @Test
  void goodLongInAnUptrendBecomesASignal() {
    Evaluation result =
        evaluator.evaluate(
            verdict(Direction.LONG, 4),
            MarketRegime.TRENDING_UP,
            Fixtures.snapshot(98000),
            ENTRY,
            Fixtures.BTC);

    assertThat(result)
        .isInstanceOfSatisfying(
            Evaluation.Accepted.class,
            a -> {
              assertThat(a.signal().direction()).isEqualTo(Direction.LONG);
              // 0.5% of 10,000 = 50; 600 risk x 0.001 = 0.6 per contract -> 83 contracts.
              assertThat(a.signal().size().contracts()).isEqualTo(83);
              assertThat(a.signal().tracking().status()).isEqualTo(SignalStatus.NEW);
            });
  }

  @Test
  void noTradeIsSkippedWithTheAiReasoning() {
    var noTrade =
        new SetupJudgement(false, null, SetupType.NONE, 1, "x", "Too extended.", List.of(), null);

    assertThat(evaluate(noTrade, MarketRegime.RANGING, 98000))
        .isEqualTo(new Evaluation.Rejected(SkipReason.NO_SETUP, "Too extended."));
  }

  @Test
  void lowConvictionIsSkipped() {
    assertThat(reason(evaluate(verdict(Direction.LONG, 2), MarketRegime.TRENDING_UP, 98000)))
        .isEqualTo(SkipReason.LOW_CONVICTION);
  }

  @Test
  void shortAgainstAnUptrendIsSkipped() {
    assertThat(reason(evaluate(verdict(Direction.SHORT, 5), MarketRegime.TRENDING_UP, 98000)))
        .isEqualTo(SkipReason.COUNTER_TREND);
  }

  @Test
  void shortAtTheTopOfARangeIsAllowed() {
    // Resistance just above (stop 1 ATR), support 2,000 below: R:R 3.
    Evaluation result =
        evaluator.evaluate(
            verdict(Direction.SHORT, 4),
            MarketRegime.RANGING,
            Fixtures.snapshot(96200, 94000),
            ENTRY,
            Fixtures.BTC);

    assertThat(result).isInstanceOf(Evaluation.Accepted.class);
  }

  @Test
  void inARangeTheRoomToTheNextSwingLevelMustPayTheMinimum() {
    // Room 600 for 600 risk is 1R, below 1.5R.
    assertThat(reason(evaluate(verdict(Direction.LONG, 5), MarketRegime.RANGING, 96600)))
        .isEqualTo(SkipReason.LOW_REWARD_TO_RISK);
  }

  @Test
  void withTheTrendTheLastSwingHighOnlyNeedsRoomForTheFirstTarget() {
    // ADR-0029: the same 1R of room is enough for a long in an uptrend (higher highs expected).
    assertThat(evaluate(verdict(Direction.LONG, 5), MarketRegime.TRENDING_UP, 96600))
        .isInstanceOf(Evaluation.Accepted.class);
    // But a swing high before the first target (96,600) still blocks it.
    assertThat(reason(evaluate(verdict(Direction.LONG, 5), MarketRegime.TRENDING_UP, 96400)))
        .isEqualTo(SkipReason.LOW_REWARD_TO_RISK);
  }

  private Evaluation evaluate(SetupJudgement judgement, MarketRegime regime, double swingHigh) {
    return evaluator.evaluate(judgement, regime, Fixtures.snapshot(swingHigh), ENTRY, Fixtures.BTC);
  }

  private static SkipReason reason(Evaluation evaluation) {
    return ((Evaluation.Rejected) evaluation).reason();
  }

  private static SetupJudgement verdict(Direction direction, int conviction) {
    return new SetupJudgement(
        true,
        direction,
        SetupType.TREND_PULLBACK,
        conviction,
        "Close below EMA 50",
        "Pullback.",
        List.of(),
        "Buying: a dip in an uptrend.");
  }
}
