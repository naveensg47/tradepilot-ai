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
 * @param readCost expected cost of the next ordinary market read, for spreading reads over the day:
 *     the usual model only, and steady early in the day (ADR-0128)
 */
public record AiBudgetStatus(
    BigDecimal limitDollars,
    BigDecimal spentDollars,
    long calls,
    BigDecimal costPerCall,
    BigDecimal readCost) {

  /**
   * With the average cost as the expected cost of a read.
   *
   * @param limitDollars the daily cap
   * @param spentDollars spent so far today
   * @param calls billed calls today
   * @param costPerCall average cost of one call
   */
  public AiBudgetStatus(
      BigDecimal limitDollars, BigDecimal spentDollars, long calls, BigDecimal costPerCall) {
    this(limitDollars, spentDollars, calls, costPerCall, costPerCall);
  }
}
