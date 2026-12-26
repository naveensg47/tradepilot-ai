package ai.tradepilot.signal.adopted;

import ai.tradepilot.analysis.judge.CodeCandidate;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.util.Locale;

/**
 * How a strategy's signal is put to the AI. Shared by live trading and the test on past signals
 * (ADR-0142), so the test asks exactly what live trading asks.
 */
public final class StrategyCandidate {

  private StrategyCandidate() {}

  /**
   * The signal with the strategy's fixed stop and target.
   *
   * @param strategy the strategy
   * @param direction what it signals
   * @param entry the closing price
   * @param tickSize the market's price step
   * @return the plan the AI confirms or rejects
   */
  public static CodeCandidate of(
      AdoptedStrategy strategy, Direction direction, BigDecimal entry, BigDecimal tickSize) {
    TradeLevels plan = SetupEvaluator.fixedLevels(direction, entry, tickSize, strategy);
    return new CodeCandidate(
        strategy.style().name(),
        direction,
        SetupEvaluator.setupTypeOf(strategy.family()),
        reason(strategy, direction),
        plan.entry(),
        plan.stop(),
        plan.target1(),
        plan.rewardToRisk());
  }

  /** The signal in words, with the strategy's rules. */
  static String reason(AdoptedStrategy s, Direction direction) {
    return "Adopted strategy %s%s %s on %s candles, stop %s / target %s points, signals %s"
        .formatted(
            s.regime() == null ? "" : "(%s part of a playbook) ".formatted(plainMarket(s.regime())),
            s.family().name().toLowerCase(Locale.ROOT).replace('_', ' '),
            s.params(),
            s.timeframe().code(),
            s.stopPoints().toPlainString(),
            s.targetPoints().toPlainString(),
            direction);
  }

  /** "trending" or "sideways". */
  static String plainMarket(PlaybookRegime market) {
    return market == PlaybookRegime.TRENDING ? "trending" : "sideways";
  }
}
