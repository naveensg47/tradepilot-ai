package ai.tradepilot.risk.discipline;

import ai.tradepilot.risk.results.ResultsSize;
import java.math.BigDecimal;
import java.util.List;

/**
 * The gate's answer for one trade.
 *
 * @param allowed {@code true} only when there is no veto
 * @param state account state at the time of the check
 * @param vetoes every reason the trade was refused; empty when allowed
 * @param allowedRiskPct the most risk this trade may take, in percent of equity: the account's risk
 *     per trade, never above the hard cap, and never above the last trade's risk after a loss
 * @param usualRiskPct the risk it would take without the cuts for safety modes (ADR-0127) and
 *     recent results (ADR-0138); the same as {@code allowedRiskPct} when nothing is cut
 * @param results what the market's recent results did to the size (ADR-0138)
 * @param cutWhy why the trade is smaller than usual, in plain words; {@code null} when it is not
 */
public record PreTradeVerdict(
    boolean allowed,
    DisciplineState state,
    List<Veto> vetoes,
    BigDecimal allowedRiskPct,
    BigDecimal usualRiskPct,
    ResultsSize results,
    String cutWhy) {

  /**
   * A verdict on a trade of the usual size.
   *
   * @param allowed {@code true} only when there is no veto
   * @param state account state at the time of the check
   * @param vetoes every reason the trade was refused
   * @param allowedRiskPct the most risk this trade may take
   */
  public PreTradeVerdict(
      boolean allowed, DisciplineState state, List<Veto> vetoes, BigDecimal allowedRiskPct) {
    this(allowed, state, vetoes, allowedRiskPct, allowedRiskPct, ResultsSize.USUAL, null);
  }

  /** Copies the vetoes, keeps {@code allowed} consistent and the usual risk never the lower. */
  public PreTradeVerdict {
    vetoes = List.copyOf(vetoes);
    usualRiskPct = usualRiskPct.max(allowedRiskPct);
    if (allowed != vetoes.isEmpty()) {
      throw new IllegalArgumentException("allowed must be true exactly when there is no veto");
    }
  }
}
