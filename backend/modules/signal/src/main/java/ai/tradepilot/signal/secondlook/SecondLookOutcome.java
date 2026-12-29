package ai.tradepilot.signal.secondlook;

/** What the market did after a second look (ADR-0134), whether or not the trade was entered. */
public enum SecondLookOutcome {
  /** The first target came before the stop. */
  TARGET,
  /** The stop came first, or both inside the same minute. */
  STOP,
  /** Neither came in the time it is followed; judged at the last price. */
  RAN_OUT
}
