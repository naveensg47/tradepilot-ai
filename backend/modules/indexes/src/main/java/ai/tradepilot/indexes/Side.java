package ai.tradepilot.indexes;

import java.math.BigDecimal;

/** Which way a suggestion goes. */
public enum Side {
  /** Earns when the index rises. */
  BUY(1),
  /** Earns when the index falls. */
  SELL(-1);

  private final BigDecimal sign;

  /**
   * @param sign 1 for a buy, -1 for a sell
   */
  Side(int sign) {
    this.sign = BigDecimal.valueOf(sign);
  }

  /**
   * Points won by a move from one price to another.
   *
   * @param from first price
   * @param to second price
   * @return positive when the move helps this side
   */
  public BigDecimal gain(BigDecimal from, BigDecimal to) {
    return to.subtract(from).multiply(sign);
  }

  /**
   * A price some points away in this side's favour.
   *
   * @param price start price
   * @param points distance; negative goes against this side
   * @return the price there
   */
  public BigDecimal ahead(BigDecimal price, BigDecimal points) {
    return price.add(points.multiply(sign));
  }
}
