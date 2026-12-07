package ai.tradepilot.analysis.judge;

/** The kind of setup the AI recognised. Recorded so results can later be compared per type. */
public enum SetupType {
  /** Entry on a pullback within an established trend. */
  TREND_PULLBACK,
  /** Price leaving a range or level with momentum. */
  BREAKOUT,
  /** Fade at the edge of a range back towards its middle. */
  RANGE_REVERSAL,
  /** Continuation of a strong move without a pullback. */
  MOMENTUM_CONTINUATION,
  /** No setup. */
  NONE
}
