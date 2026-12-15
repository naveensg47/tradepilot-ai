package ai.tradepilot.backtest.research.engine;

/**
 * Trading costs of a research trade (ADR-0030, made more realistic by ADR-0067).
 *
 * <ul>
 *   <li>The entry is a market order at the next candle's open: taker fee, half the bid-ask spread
 *       and slippage.
 *   <li>A target is a resting limit order: maker fee, no slippage, but it only fills when the price
 *       trades {@code targetThroughPoints} beyond it (a touch is not a fill: the queue ahead of us
 *       may take all of it).
 *   <li>Stops and time exits are market orders: taker fee, half spread and slippage. A stop fires
 *       in a fast market, so it also slips {@code stopSlipAtr} times the average true range.
 *   <li>Tax is charged on every fee (18% GST on Delta India).
 *   <li>Perpetual funding is paid or received at every settlement the trade is open for.
 * </ul>
 *
 * @param makerRate maker fee, fraction of notional (0.0002 = 0.02%)
 * @param takerRate taker fee, fraction of notional
 * @param taxRate tax on fees, fraction of the fee
 * @param slippagePoints price lost on every market fill, in points
 * @param spreadPoints full bid-ask spread in points; each market fill pays half of it
 * @param stopSlipAtr extra stop slippage as a fraction of the average true range
 * @param targetThroughPoints how far beyond the target the price must trade to fill it
 * @param funding perpetual funding
 */
public record CostModel(
    double makerRate,
    double takerRate,
    double taxRate,
    double slippagePoints,
    double spreadPoints,
    double stopSlipAtr,
    double targetThroughPoints,
    FundingRates funding) {

  /** Rejects negative costs. */
  public CostModel {
    if (makerRate < 0
        || takerRate < 0
        || taxRate < 0
        || slippagePoints < 0
        || spreadPoints < 0
        || stopSlipAtr < 0
        || targetThroughPoints < 0) {
      throw new IllegalArgumentException("costs must not be negative");
    }
    funding = funding == null ? FundingRates.NONE : funding;
  }

  /**
   * Fees and fixed slippage only, as before ADR-0067: no spread, no fast-market slippage, a touch
   * fills the target and no funding.
   *
   * @param makerRate maker fee, fraction
   * @param takerRate taker fee, fraction
   * @param taxRate tax on fees, fraction
   * @param slippagePoints slippage per market fill, points
   */
  public CostModel(double makerRate, double takerRate, double taxRate, double slippagePoints) {
    this(makerRate, takerRate, taxRate, slippagePoints, 0, 0, 0, FundingRates.NONE);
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

  /**
   * Price lost on one market fill: half the spread plus slippage.
   *
   * @return points
   */
  public double marketFillCost() {
    return spreadPoints / 2 + slippagePoints;
  }

  /**
   * The same costs made {@code factor} times worse (fees, spread, slippage, funding paid), to check
   * that a strategy's edge is not just a little more than today's costs (ADR-0067).
   *
   * @param factor at least 1
   * @return stressed costs
   */
  public CostModel stressed(double factor) {
    if (factor < 1) {
      throw new IllegalArgumentException("A stress factor must be at least 1");
    }
    return new CostModel(
        makerRate * factor,
        takerRate * factor,
        taxRate,
        slippagePoints * factor,
        spreadPoints * factor,
        stopSlipAtr * factor,
        targetThroughPoints,
        funding.stressed(factor));
  }
}
