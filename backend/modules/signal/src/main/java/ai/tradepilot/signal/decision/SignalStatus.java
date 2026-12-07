package ai.tradepilot.signal.decision;

/**
 * Where a signal's paper trade stands (ADR-0019). The tracker moves it on live prices; from Phase
 * 2c the autopilot's managed trade tells the real story and the tracker keeps measuring the plan.
 */
public enum SignalStatus {
  /** Created; waiting for the live price to reach the entry within the entry window. */
  NEW,
  /** Entry reached; following the stop, the targets and the time stop. */
  ACTIVE,
  /** The price never reached the entry within the entry window. */
  EXPIRED,
  /** The stop was hit (possibly after reaching target 1 or 2). */
  STOPPED,
  /** Target 3 was reached. */
  TARGET_HIT,
  /** Neither stop nor target 3 within the maximum holding time; closed at the last price. */
  TIMED_OUT;

  /**
   * @return true while the tracker still follows the signal
   */
  public boolean isOpen() {
    return this == NEW || this == ACTIVE;
  }
}
