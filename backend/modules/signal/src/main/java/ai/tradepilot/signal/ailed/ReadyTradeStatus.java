package ai.tradepilot.signal.ailed;

/** Where a ready trade stands (ADR-0039). */
public enum ReadyTradeStatus {
  /** Armed; code watches the price. */
  WAITING,
  /** The price reached the trigger; a signal was made. */
  FIRED,
  /** The idea's time ran out. */
  EXPIRED,
  /** A newer read replaced it. */
  REPLACED,
  /** The price reached the stop before the trigger, so the idea was wrong. */
  STOPPED_OUT_FIRST
}
