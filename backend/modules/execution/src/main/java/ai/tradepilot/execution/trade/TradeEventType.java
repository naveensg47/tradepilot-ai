package ai.tradepilot.execution.trade;

/** Kinds of rows in a trade's audit log. */
public enum TradeEventType {
  /** The bracket order was sent to the exchange. */
  SENT,
  /** The exchange accepted it. */
  ACCEPTED,
  /** The exchange refused it, or a last check before sending stopped it. */
  REJECTED,
  /** The answer was lost; the order will be looked up. */
  UNCONFIRMED,
  /** The entry filled (fully or partly). */
  FILLED,
  /** The entry did not fill in time and was cancelled. */
  EXPIRED,
  /** The entry was cancelled before it filled. */
  CANCELLED,
  /** The position closed. */
  CLOSED,
  /** The trade and the exchange disagree. */
  MISMATCH
}
