package ai.tradepilot.analysis.tradeopinion;

/** What the AI thinks of a trade a fixed rule took (ADR-0175). */
public enum TradeVerdict {
  /** The market supports the trade. */
  AGREES,
  /** As much speaks for the trade as against it. */
  UNSURE,
  /** The market speaks against the trade. */
  DISAGREES
}
