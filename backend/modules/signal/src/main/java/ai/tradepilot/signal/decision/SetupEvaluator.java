package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Applies the code rules to an AI verdict, in order, and stops at the first that fails:
 *
 * <ol>
 *   <li>the AI must see a setup ({@code NO_SETUP});
 *   <li>its conviction must reach the minimum ({@code LOW_CONVICTION});
 *   <li>it must not fight a trending regime ({@code COUNTER_TREND});
 *   <li>enough reward for the risk ({@code LOW_REWARD_TO_RISK}): against a range edge or without a
 *       trend, the room to the nearest swing level must be at least the style's minimum (1.5R for
 *       Intraday). With the trend, the last swing high (for a long) is expected to break, so it
 *       only needs room for the first target (1R); with point targets the target itself must still
 *       pay the style's minimum (ADR-0029);
 *   <li>at least one contract must fit the risk budget ({@code SIZE_TOO_SMALL}).
 * </ol>
 *
 * <p>The trader's trading style (ADR-0029) sets the conviction, reward-to-risk and stop rules and,
 * for Scalp, point targets; risk and sizing never depend on the style.
 *
 * <p>Pure logic with no I/O, so every rule is unit-tested and the same code runs in backtests.
 */
@Component
public class SetupEvaluator {

  private final SignalSettings settings;
  private final LevelCalculator levels;
  private final PositionSizer sizer;

  /**
   * @param settings signal rules
   * @param levels level calculator
   * @param sizer position sizer
   */
  public SetupEvaluator(SignalSettings settings, LevelCalculator levels, PositionSizer sizer) {
    this.settings = settings;
    this.levels = levels;
    this.sizer = sizer;
  }

  /**
   * Evaluates one verdict.
   *
   * @param judgement the AI verdict
   * @param regime regime label from code
   * @param indicators indicators at the analysed candle
   * @param entry entry price (the candle close)
   * @param instrument contract specification (tick size, contract value)
   * @return the plan or the reason to skip
   */
  public Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument) {
    return evaluate(judgement, regime, indicators, entry, instrument, settings, levels, null);
  }

  /**
   * Evaluates one verdict with a trading style's rules (ADR-0029).
   *
   * @param judgement the AI verdict (or the code candidate, in backtests)
   * @param regime regime label from code
   * @param indicators indicators at the analysed candle
   * @param entry entry price (the candle close)
   * @param instrument contract specification (tick size, contract value)
   * @param style the style's profile
   * @return the plan or the reason to skip
   */
  public Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument,
      StyleProfile style) {
    SignalSettings styled = settings.withStyle(style);
    return evaluate(
        judgement,
        regime,
        indicators,
        entry,
        instrument,
        styled,
        new LevelCalculator(styled),
        style.targetPointsOf(instrument.symbol()));
  }

  /**
   * Evaluates one verdict with this evaluator's own rules and point targets; used by backtests,
   * whose strategy already carries the style's rules.
   *
   * @param judgement the verdict
   * @param regime regime label from code
   * @param indicators indicators at the analysed candle
   * @param entry entry price
   * @param instrument contract specification
   * @param targetPoints first target in price points, or {@code null} for R targets
   * @return the plan or the reason to skip
   */
  public Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument,
      BigDecimal targetPoints) {
    return evaluate(
        judgement, regime, indicators, entry, instrument, settings, levels, targetPoints);
  }

  /** Applies the rules in order with the given settings. */
  private Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument,
      SignalSettings settings,
      LevelCalculator levels,
      BigDecimal targetPoints) {
    if (!judgement.trade()) {
      return new Evaluation.Rejected(SkipReason.NO_SETUP, judgement.reasoning());
    }
    if (judgement.conviction() < settings.minConviction()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_CONVICTION,
          "Conviction %d is below the minimum of %d"
              .formatted(judgement.conviction(), settings.minConviction()));
    }
    Direction direction = judgement.direction();
    if ((regime == MarketRegime.TRENDING_UP && direction == Direction.SHORT)
        || (regime == MarketRegime.TRENDING_DOWN && direction == Direction.LONG)) {
      return new Evaluation.Rejected(
          SkipReason.COUNTER_TREND, "%s against a %s market".formatted(direction, regime));
    }
    TradeLevels plan =
        levels.calculate(direction, entry, indicators, instrument.tickSize(), targetPoints);
    boolean withTrend =
        (regime == MarketRegime.TRENDING_UP && direction == Direction.LONG)
            || (regime == MarketRegime.TRENDING_DOWN && direction == Direction.SHORT);
    Optional<String> lowReward = lowReward(plan, withTrend, targetPoints, settings);
    if (lowReward.isPresent()) {
      return new Evaluation.Rejected(SkipReason.LOW_REWARD_TO_RISK, lowReward.get());
    }
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            entry,
            plan.stop(),
            contractValue,
            settings.referenceEquity(),
            settings.riskPct(),
            settings.maxLeverage());
    if (size.contracts() == 0) {
      return new Evaluation.Rejected(
          SkipReason.SIZE_TOO_SMALL,
          "One contract risks more than %s%% of %s"
              .formatted(
                  settings.riskPct().toPlainString(), settings.referenceEquity().toPlainString()));
    }
    return new Evaluation.Accepted(
        new TradeSignal(
            direction,
            judgement.setupType(),
            judgement.conviction(),
            plan,
            size,
            settings.referenceEquity(),
            SignalTracking.created(),
            null));
  }

  /**
   * Checks the reward rule; see the class comment.
   *
   * @return why the reward is too low, or empty
   */
  private static Optional<String> lowReward(
      TradeLevels plan, boolean withTrend, BigDecimal targetPoints, SignalSettings settings) {
    BigDecimal min = settings.minRewardToRisk();
    if (!withTrend) {
      return plan.rewardToRisk().compareTo(min) < 0
          ? Optional.of(
              "Reward-to-risk %s to the nearest swing level %s is below %s"
                  .formatted(
                      plan.rewardToRisk().toPlainString(),
                      plan.opposingLevel() == null ? "-" : plan.opposingLevel().toPlainString(),
                      min.toPlainString()))
          : Optional.empty();
    }
    BigDecimal risk = plan.riskPerUnit();
    if (targetPoints != null && targetPoints.signum() > 0) {
      BigDecimal targetR = targetPoints.divide(risk, 2, RoundingMode.DOWN);
      if (targetR.compareTo(min) < 0) {
        return Optional.of(
            "The %s-point target pays only %sR: the stop behind the last swing needs %s points"
                .formatted(
                    targetPoints.stripTrailingZeros().toPlainString(),
                    targetR.toPlainString(),
                    risk.stripTrailingZeros().toPlainString()));
      }
    }
    if (plan.opposingLevel() != null) {
      BigDecimal room = plan.opposingLevel().subtract(plan.entry()).abs();
      BigDecimal firstTarget = plan.target1().subtract(plan.entry()).abs();
      if (room.compareTo(firstTarget) < 0) {
        return Optional.of(
            "The swing level %s comes before the first target %s"
                .formatted(plan.opposingLevel().toPlainString(), plan.target1().toPlainString()));
      }
    }
    return Optional.empty();
  }
}
