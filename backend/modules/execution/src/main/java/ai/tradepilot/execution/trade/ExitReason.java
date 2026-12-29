package ai.tradepilot.execution.trade;

/** What closed a trade. */
public enum ExitReason {
  /** The stop-loss order on the exchange filled. */
  STOP_LOSS,
  /** The take-profit order on the exchange filled. */
  TAKE_PROFIT,
  /** The kill switch closed it. */
  KILL_SWITCH,
  /** The stop-loss filled after the trade manager moved it to the entry price. */
  BREAK_EVEN,
  /** The stop-loss filled after the trade manager trailed it behind the price. */
  TRAILING_STOP,
  /** The trade manager closed it: target 1 did not come within the time allowed. */
  TIME_STOP,
  /** The trade manager closed it: the AI saw a setup in the other direction. */
  EARLY_EXIT,
  /**
   * The trade manager closed it: it was losing or flat when gold was about to close for the weekend
   * (ADR-0120).
   */
  WEEKEND_CLOSE,
  /**
   * The trade manager closed it: a sideways trial trade made room for a strategy or the AI, whose
   * trade was ready on the same market (ADR-0173).
   */
  MADE_WAY,
  /** Closed by hand from the app. */
  MANUAL,
  /** Something else closed it, for example by hand on the exchange. */
  OTHER
}
