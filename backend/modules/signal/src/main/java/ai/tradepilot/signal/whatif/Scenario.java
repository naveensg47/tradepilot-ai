package ai.tradepilot.signal.whatif;

import java.math.BigDecimal;

/**
 * One rule replayed over the period's finished calls. Results are in R (one R = the call's planned
 * risk, entry to stop), so Bitcoin and gold calls add up fairly.
 *
 * @param key stable id, for the API and tests
 * @param label plain-language name
 * @param group which comparison it belongs to (overall, conviction, instrument, side, session,
 *     exit)
 * @param calls finished calls under this rule
 * @param wins calls that ended in profit
 * @param losses calls that ended in a loss
 * @param winRatePct wins out of wins plus losses, in percent; {@code null} without any
 * @param totalR sum of results in R
 * @param averageR average result per call in R (the expectancy); {@code null} without calls
 * @param maxDrawdownR deepest fall from a running high, in R, as a positive number
 * @param estimate {@code true} when results are estimated from how far price went (exit rules)
 */
public record Scenario(
    String key,
    String label,
    String group,
    int calls,
    int wins,
    int losses,
    BigDecimal winRatePct,
    BigDecimal totalR,
    BigDecimal averageR,
    BigDecimal maxDrawdownR,
    boolean estimate) {}
