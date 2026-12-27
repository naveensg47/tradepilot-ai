package ai.tradepilot.backtest.research.search;

import java.util.ArrayList;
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
 * @param luckPct how often the best of all the search's tries would look at least this strong by
 *     luck alone, 0-100 (ADR-0150); {@code null} with too few trades, and in older searches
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
    Double luckPct,
    List<Check> checks) {

  /** Code of the check that allows for how many combinations were tried (ADR-0150). */
  public static final String BEATS_LUCK = "BEATS_LUCK";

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
   * Returns {@code true} when every check passed that looks at the strategy alone, whatever the
   * comparison with luck says. That was the whole test before ADR-0150.
   *
   * @return all others passed
   */
  public boolean allPassedButLuck() {
    return checks.stream().allMatch(c -> c.passed() || c.code().equals(BEATS_LUCK));
  }

  /**
   * The same report with one more check: did it do better than luck could.
   *
   * @param pct {@link #luckPct}, or {@code null} when it traded too little to tell
   * @param check the check
   * @return the longer report
   */
  RobustnessReport withLuck(Double pct, Check check) {
    List<Check> all = new ArrayList<>(checks);
    all.add(check);
    return new RobustnessReport(
        profitableFolds,
        folds,
        neighbourAvgR,
        stressFactor,
        stressedUnseenAvgR,
        edgeConfidencePct,
        edgeLowAvgR,
        worstLikelyDrawdownR,
        avgCostR,
        pct,
        all);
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
