package ai.tradepilot.backtest.research.search;

import java.util.List;

/**
 * How far a strategy's replay can be trusted (ADR-0067): the checks a "held up" verdict needs, each
 * with a plain-language detail for the screen, and the numbers behind them.
 *
 * @param profitableFolds consecutive parts of the training months that made money
 * @param folds parts of the training months with at least three trades
 * @param neighbourAvgR mean training result per trade of the nearest stop and target settings;
 *     {@code null} when there are none (a playbook, or a one-setting grid)
 * @param stressFactor how much worse the costs were made in the stress check
 * @param stressedUnseenAvgR result per trade on the unseen months with those costs, R
 * @param edgeConfidencePct share of bootstrap resamples of the unseen trades with a positive mean
 * @param edgeLowAvgR 5th percentile of those means: a cautious estimate of the edge, R
 * @param worstLikelyDrawdownR 95th percentile of the drawdown over all trades in shuffled order, R
 * @param avgCostR mean cost per unseen trade (fees, spread, slippage, funding), R
 * @param checks the checks, in the order shown
 */
public record RobustnessReport(
    int profitableFolds,
    int folds,
    Double neighbourAvgR,
    double stressFactor,
    double stressedUnseenAvgR,
    double edgeConfidencePct,
    double edgeLowAvgR,
    double worstLikelyDrawdownR,
    double avgCostR,
    List<Check> checks) {

  /** Copies the checks. */
  public RobustnessReport {
    checks = checks == null ? List.of() : List.copyOf(checks);
  }

  /**
   * Returns {@code true} when every check passed.
   *
   * @return all passed
   */
  public boolean allPassed() {
    return checks.stream().allMatch(Check::passed);
  }

  /**
   * One check.
   *
   * @param code stable name, for example {@code SURVIVES_HIGHER_COSTS}
   * @param passed did it pass
   * @param detail one plain sentence with the numbers
   */
  public record Check(String code, boolean passed, String detail) {}
}
