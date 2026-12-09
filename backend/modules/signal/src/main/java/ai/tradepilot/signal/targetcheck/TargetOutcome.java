package ai.tradepilot.signal.targetcheck;

/** How one replayed setup ended, judged against the trader's point target. */
public enum TargetOutcome {
  /** Price reached the target before the stop-loss. */
  TARGET,
  /** Price hit the stop-loss first (also when both happened inside the same candle). */
  STOP,
  /** Neither within the holding time. */
  TIMED_OUT,
  /** A real signal whose limit entry price was never touched, so no trade. */
  NOT_FILLED
}
