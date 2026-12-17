package ai.tradepilot.signal.baseline;

/** How a code-baseline setup would have ended (R16). */
public enum BaselineOutcome {
  /** The target came first. */
  WIN,
  /** The stop came first (or both in one candle: the stop is counted). */
  LOSS,
  /** Neither within the holding time; scored at the last close. */
  TIMED_OUT,
  /** No candles after the close yet, or none stored. */
  NO_DATA,
  /** The stop or target was on the wrong side of the entry; not scored. */
  INVALID
}
