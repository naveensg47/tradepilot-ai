package ai.tradepilot.analysis.judge.claude;

import java.math.BigDecimal;

/**
 * Today's AI spending against the daily cap (UTC day).
 *
 * @param limitDollars the daily cap in US dollars
 * @param spentDollars spent so far today, from the tokens Claude billed
 * @param calls billed calls today
 * @param costPerCall average cost of one call: today's average, or the configured estimate before
 *     the first call of the day
 */
public record AiBudgetStatus(
    BigDecimal limitDollars, BigDecimal spentDollars, long calls, BigDecimal costPerCall) {}
