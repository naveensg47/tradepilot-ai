package ai.tradepilot.analysis.secondlook;

/** What came out of the second look at a waiting trade (ADR-0134). */
public enum SecondLookVerdict {
  /** The plan's reason still stands. */
  ENTER,
  /** The plan's reason is gone. */
  SKIP,
  /** No answer in time (slow, offline, budget used up); the trade is entered as planned. */
  NO_ANSWER
}
