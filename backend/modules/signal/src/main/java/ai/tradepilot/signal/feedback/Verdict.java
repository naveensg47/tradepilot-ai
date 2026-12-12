package ai.tradepilot.signal.feedback;

/** The trader's verdict on one AI call: thumbs up or thumbs down. */
public enum Verdict {
  /** Thumbs up: a sound call, whatever the result. */
  GOOD,
  /** Thumbs down: a call the trader would not have made. */
  BAD
}
