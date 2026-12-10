package ai.tradepilot.backtest.research.engine;

/**
 * Trading costs of a research trade, as fractions (ADR-0030). The entry is a market order at the
 * next candle's open (taker fee and slippage); a target is a resting limit order (maker fee, no
 * slippage); stops and time exits are market orders (taker fee and slippage). Tax is charged on
 * every fee (18% GST on Delta India).
 *
 * @param makerRate maker fee, fraction of notional (0.0002 = 0.02%)
 * @param takerRate taker fee, fraction of notional
 * @param taxRate tax on fees, fraction of the fee
 * @param slippagePoints price lost on every market fill, in points
 */
public record CostModel(double makerRate, double takerRate, double taxRate, double slippagePoints) {

  /** Rejects negative costs. */
  public CostModel {
    if (makerRate < 0 || takerRate < 0 || taxRate < 0 || slippagePoints < 0) {
      throw new IllegalArgumentException("costs must not be negative");
    }
  }

  /**
   * Fee with tax for one fill of one unit.
   *
   * @param price fill price
   * @param maker {@code true} for a resting limit order
   * @return fee in points
   */
  public double fee(double price, boolean maker) {
    return price * (maker ? makerRate : takerRate) * (1 + taxRate);
  }
}
