package ai.tradepilot.risk.sizing;

import java.math.BigDecimal;

/**
 * A position size computed by code from the stop distance.
 *
 * @param contracts whole contracts to trade; 0 means the trade is too small to size
 * @param riskAmount money lost if the stop is hit, before fees and slippage
 * @param notional position value at the entry price
 * @param leverage notional divided by equity
 * @param cappedByLeverage {@code true} when the leverage cap, not the risk budget, set the size
 */
public record PositionSize(
    long contracts,
    BigDecimal riskAmount,
    BigDecimal notional,
    BigDecimal leverage,
    boolean cappedByLeverage) {}
