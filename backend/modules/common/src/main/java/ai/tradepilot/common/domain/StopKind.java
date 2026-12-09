package ai.tradepilot.common.domain;

/** Kind of a stop order that waits for a trigger price, such as the two legs of a bracket. */
public enum StopKind {
  /** Closes a position at a loss when the price moves against it. */
  STOP_LOSS,
  /** Closes a position at a profit when the price reaches the target. */
  TAKE_PROFIT,
  /** Any other stop order the exchange reports (for example a trailing stop). */
  OTHER
}
