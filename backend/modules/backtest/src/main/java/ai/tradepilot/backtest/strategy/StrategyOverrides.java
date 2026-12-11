package ai.tradepilot.backtest.strategy;

import java.math.BigDecimal;

/**
 * "What if" changes for one backtest, leaving the live settings untouched (ADR-0027). Each value
 * left {@code null} keeps the live value. Only the settings a trader most often wants to compare
 * are offered; ranges are checked when the changed {@link StrategyConfig} is built.
 *
 * @param riskPct risk per trade, percent of the balance (0.1-50)
 * @param minRewardToRisk smallest room to the opposing swing level, in R
 * @param partialFraction share sold at target 1 (0-1)
 * @param trailAtrMultiple trailing stop distance, in ATR (0.5-50)
 * @param timeStopBars candles allowed to reach target 1 (1-500)
 * @param maxTradesPerDay entries per day (1-50)
 * @param dailyLossPct daily loss limit, percent (0.5-50)
 */
public record StrategyOverrides(
    BigDecimal riskPct,
    BigDecimal minRewardToRisk,
    BigDecimal partialFraction,
    BigDecimal trailAtrMultiple,
    Integer timeStopBars,
    Integer maxTradesPerDay,
    BigDecimal dailyLossPct) {

  /**
   * Is anything changed?
   *
   * @return {@code true} when at least one value is set
   */
  public boolean any() {
    return riskPct != null
        || minRewardToRisk != null
        || partialFraction != null
        || trailAtrMultiple != null
        || timeStopBars != null
        || maxTradesPerDay != null
        || dailyLossPct != null;
  }
}
