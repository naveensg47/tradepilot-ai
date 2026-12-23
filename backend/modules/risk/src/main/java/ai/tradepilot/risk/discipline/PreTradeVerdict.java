package ai.tradepilot.risk.discipline;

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
 * @param usualRiskPct the risk it would take without the safety modes' cut (ADR-0127); the same as
 *     {@code allowedRiskPct} when none is on
 */
public record PreTradeVerdict(
    boolean allowed,
    DisciplineState state,
    List<Veto> vetoes,
    BigDecimal allowedRiskPct,
    BigDecimal usualRiskPct) {

  /**
   * A verdict with no safety mode on.
   *
   * @param allowed {@code true} only when there is no veto
   * @param state account state at the time of the check
   * @param vetoes every reason the trade was refused
   * @param allowedRiskPct the most risk this trade may take
   */
  public PreTradeVerdict(
      boolean allowed, DisciplineState state, List<Veto> vetoes, BigDecimal allowedRiskPct) {
    this(allowed, state, vetoes, allowedRiskPct, allowedRiskPct);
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
