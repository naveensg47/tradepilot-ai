package ai.tradepilot.signal.levels;

import java.math.BigDecimal;

/**
 * Prices of a trade plan, all rounded to the instrument's tick size. R (risk per unit) is the
 * distance from entry to stop; targets sit at 1R, 2R and 3R.
 *
 * @param entry entry price (the close of the analysed candle)
 * @param stop stop-loss price, placed on the exchange with the entry (bracket order, Phase 2c)
 * @param target1 first target, 1R: partial exit and stop to break-even
 * @param target2 second target, 2R
 * @param target3 final target, 3R
 * @param riskPerUnit distance from entry to stop
 * @param rewardToRisk reward to the nearest opposing swing level divided by R, capped
 * @param opposingLevel the swing level that limits the reward, or {@code null} at a fresh extreme
 */
public record TradeLevels(
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1,
    BigDecimal target2,
    BigDecimal target3,
    BigDecimal riskPerUnit,
    BigDecimal rewardToRisk,
    BigDecimal opposingLevel) {}
