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
 */
public record PreTradeVerdict(
    boolean allowed, DisciplineState state, List<Veto> vetoes, BigDecimal allowedRiskPct) {

  /** Copies the vetoes and keeps {@code allowed} consistent with them. */
  public PreTradeVerdict {
    vetoes = List.copyOf(vetoes);
    if (allowed != vetoes.isEmpty()) {
      throw new IllegalArgumentException("allowed must be true exactly when there is no veto");
    }
  }
}
