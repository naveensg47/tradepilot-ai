package ai.tradepilot.signal.decision;

import java.math.BigDecimal;

/**
 * Port: the closest stop whose costs stay a fair share of the risk (ADR-0118). Fees and slippage
 * are the same number of points however tight the stop is, so a very tight stop risks most of its
 * money on costs. The execution module implements it from the real fee rates.
 */
@FunctionalInterface
public interface CostFloor {

  /**
   * The closest stop the costs allow.
   *
   * @param symbol instrument symbol
   * @param entry entry price
   * @return the distance from the entry in price points, zero for no floor
   */
  BigDecimal minStopPoints(String symbol, BigDecimal entry);
}
