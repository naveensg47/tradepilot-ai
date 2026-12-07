package ai.tradepilot.common.domain;

/**
 * Direction of a trade idea. Kept separate from {@link OrderSide}: a long trade buys to enter and
 * sells to exit, so one direction maps to both sides over a trade's life.
 */
public enum Direction {
  LONG,
  SHORT;

  /** Returns the order side that opens a position in this direction. */
  public OrderSide entrySide() {
    return this == LONG ? OrderSide.BUY : OrderSide.SELL;
  }

  /** Returns the order side that closes a position in this direction (stop-loss and targets). */
  public OrderSide exitSide() {
    return this == LONG ? OrderSide.SELL : OrderSide.BUY;
  }

  /** Returns {@code +1} for long and {@code -1} for short, for price arithmetic. */
  public int sign() {
    return this == LONG ? 1 : -1;
  }
}
