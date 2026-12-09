package ai.tradepilot.execution.trade;

/** What closed a trade. */
public enum ExitReason {
  /** The stop-loss order on the exchange filled. */
  STOP_LOSS,
  /** The take-profit order on the exchange filled. */
  TAKE_PROFIT,
  /** The kill switch closed it. */
  KILL_SWITCH,
  /** Something else closed it, for example by hand on the exchange. */
  OTHER
}
