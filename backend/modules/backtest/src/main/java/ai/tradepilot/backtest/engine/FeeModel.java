package ai.tradepilot.backtest.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Exchange fees as a simulated broker charges them: a percentage of the notional, plus tax on the
 * fee (ADR-0027).
 *
 * @param makerPct fee for a resting limit order (the entry), percent of notional
 * @param takerPct fee for an order that takes liquidity (stops, take-profit, market exits)
 * @param taxPct tax on the fee, percent of the fee
 * @param slippageTicks ticks lost on every taker exit
 */
public record FeeModel(
    BigDecimal makerPct, BigDecimal takerPct, BigDecimal taxPct, int slippageTicks) {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  /**
   * The fee for one fill.
   *
   * @param price fill price
   * @param contracts contracts filled
   * @param contractValue underlying per contract
   * @param maker {@code true} for a resting limit order
   * @return the fee including tax, in quote currency, rounded to 1/10000
   */
  public BigDecimal fee(BigDecimal price, long contracts, BigDecimal contractValue, boolean maker) {
    BigDecimal notional = price.multiply(BigDecimal.valueOf(contracts)).multiply(contractValue);
    BigDecimal rate = (maker ? makerPct : takerPct).divide(HUNDRED);
    BigDecimal withTax = BigDecimal.ONE.add(taxPct.divide(HUNDRED));
    return notional.multiply(rate).multiply(withTax).setScale(4, RoundingMode.HALF_UP);
  }
}
