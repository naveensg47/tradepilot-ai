package ai.tradepilot.api.autopilot;

import ai.tradepilot.execution.precheck.PreTradeCheck;
import ai.tradepilot.risk.discipline.Veto;
import java.time.Instant;
import java.util.List;

/**
 * One row of the Autopilot decision feed: a signal and whether the discipline layer let it through.
 *
 * @param decisionId decision id (links to AI Insights)
 * @param symbol instrument
 * @param direction LONG or SHORT
 * @param checklistScore the signal's score, may be null
 * @param taken {@code true} when the autopilot took it
 * @param state account state at the time
 * @param vetoes every reason it was blocked
 * @param riskPct risk the trade was allowed, percent of balance
 * @param checkedAt when the check ran
 * @param mode PAPER (taken as a paper trade) or EXCHANGE (taken as a real trade on the exchange)
 * @param setupGrade A_PLUS (full per-trade risk) or STANDARD (the configured share of it,
 *     ADR-0064); the size actually used is {@code riskPct}, never implied by the grade. Null when
 *     not graded (grading off, IR-08) and for checks made before setup grades
 */
public record PreTradeCheckView(
    long decisionId,
    String symbol,
    String direction,
    Integer checklistScore,
    boolean taken,
    String state,
    List<Veto> vetoes,
    String riskPct,
    Instant checkedAt,
    String mode,
    String setupGrade) {

  /** Converts a stored check. */
  static PreTradeCheckView from(PreTradeCheck c) {
    return new PreTradeCheckView(
        c.decisionId(),
        c.symbol(),
        c.direction(),
        c.checklistScore(),
        c.allowed(),
        c.state().name(),
        c.vetoes(),
        c.allowedRiskPct().stripTrailingZeros().toPlainString(),
        c.checkedAt(),
        c.tradingMode().name(),
        c.setupGrade() == null ? null : c.setupGrade().name());
  }
}
