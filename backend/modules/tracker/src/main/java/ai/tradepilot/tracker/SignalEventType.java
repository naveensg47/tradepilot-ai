package ai.tradepilot.tracker;

/** One step in a signal's paper trade, as stored in {@code signal_event}. */
public enum SignalEventType {
  /** The price reached the entry. */
  ACTIVATED,
  /** Target 1 (1R) reached. */
  TARGET1,
  /** Target 2 (2R) reached. */
  TARGET2,
  /** Target 3 (3R) reached; the paper trade ends. */
  TARGET3,
  /** The stop was hit; the paper trade ends. */
  STOPPED,
  /** The entry was never reached within the entry window. */
  EXPIRED,
  /** The maximum holding time passed; closed at the last price. */
  TIMED_OUT
}
