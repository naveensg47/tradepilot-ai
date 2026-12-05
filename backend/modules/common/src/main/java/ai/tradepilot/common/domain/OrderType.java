package ai.tradepilot.common.domain;

/** Supported order types. */
public enum OrderType {
  /** Rests on the book at {@code limitPrice} or better. */
  LIMIT,
  /** Executes immediately against the book. */
  MARKET
}
