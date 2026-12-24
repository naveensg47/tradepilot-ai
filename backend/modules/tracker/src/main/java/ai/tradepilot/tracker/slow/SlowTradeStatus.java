package ai.tradepilot.tracker.slow;

/** Where a slow practice trade stands. */
public enum SlowTradeStatus {
  /** Still running. */
  OPEN,
  /** Closed at its target. */
  TARGET,
  /** Closed at its stop, or worse when the price jumped over it. */
  STOPPED
}
