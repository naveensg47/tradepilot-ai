package ai.tradepilot.signal.scorecard;

import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;

/** How one call ended, in a trader's words. */
public enum CallResult {
  /** The price has not reached the entry yet. */
  WAITING,
  /** In the trade: entry reached, no exit yet. */
  LIVE,
  /** The price never came to the entry. Neither won nor lost; not counted in the win rate. */
  MISSED,
  /** Ended with a profit (a target reached, the rest at break-even or better). */
  WIN,
  /** Ended with a loss. */
  LOSS,
  /** Ended at the entry price. */
  FLAT;

  /**
   * Classifies a call from its tracking.
   *
   * @param t the signal tracker's state
   * @return the result
   */
  public static CallResult of(SignalTracking t) {
    if (t.status() == SignalStatus.NEW) {
      return WAITING;
    }
    if (t.status() == SignalStatus.ACTIVE) {
      return LIVE;
    }
    if (t.status() == SignalStatus.EXPIRED) {
      return MISSED;
    }
    if (t.resultR() == null || t.resultR().signum() == 0) {
      return FLAT;
    }
    return t.resultR().signum() > 0 ? WIN : LOSS;
  }

  /** {@code true} for a call that ended with a result counted in the win rate. */
  public boolean decided() {
    return this == WIN || this == LOSS;
  }
}
