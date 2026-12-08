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
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * Applies the code rules to an AI verdict, in order, and stops at the first that fails:
 *
 * <ol>
 *   <li>the AI must see a setup ({@code NO_SETUP});
 *   <li>its conviction must reach the minimum ({@code LOW_CONVICTION});
 *   <li>it must not fight a trending regime ({@code COUNTER_TREND});
 *   <li>the reward to the opposing swing level must be at least 1.5R ({@code LOW_REWARD_TO_RISK});
 *   <li>at least one contract must fit the risk budget ({@code SIZE_TOO_SMALL}).
 * </ol>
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
    TradeLevels plan = levels.calculate(direction, entry, indicators, instrument.tickSize());
    if (plan.rewardToRisk().compareTo(settings.minRewardToRisk()) < 0) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "Reward-to-risk %s to the swing level %s is below %s"
              .formatted(
                  plan.rewardToRisk().toPlainString(),
                  plan.opposingLevel() == null ? "-" : plan.opposingLevel().toPlainString(),
                  settings.minRewardToRisk().toPlainString()));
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
}
