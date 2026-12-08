package ai.tradepilot.signal.checklist;

/** Result of one checklist item. */
public enum CheckStatus {
  /** The item holds: counts its full weight. */
  PASS,
  /** The item partly holds (reward-to-risk 1.5 to 2.0): counts half its weight. */
  PARTIAL,
  /** The item does not hold: counts zero. */
  FAIL,
  /** The item cannot be judged (data missing, or not built yet): left out of the score. */
  NA
}
