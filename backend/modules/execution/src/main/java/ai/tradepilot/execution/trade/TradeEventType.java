package ai.tradepilot.execution.trade;

/** Kinds of rows in a trade's audit log. */
public enum TradeEventType {
  /** The bracket order was sent to the exchange. */
  SENT,
  /**
   * The plan, made on real-market candles, was moved to the testnet's live price before sending
   * (ADR-0034).
   */
  PRICE_ALIGNED,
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
  /** The recorded result was wrong and now follows Delta's fills; the text keeps the old one. */
  RESULT_CORRECTED,
  /** Target 1 reached: part of the position was taken off. */
  PARTIAL_EXIT,
  /** The trade manager moved the stop-loss on the exchange. */
  STOP_MOVED,
  /** The stop-loss was missing on the exchange and the app put it back (ADR-0155). */
  STOP_RESTORED,
  /** The last part of a scalp runs on as a swing (ADR-0121). */
  SWING_RUNNER,
  /** The trade manager sent a market order to close the position. */
  EXIT_SENT,
  /** The trade and the exchange disagree. */
  MISMATCH
}
