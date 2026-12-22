package ai.tradepilot.risk.quiet;

/** What a holiday changes for new trades (ADR-0119). Open trades are always managed as usual. */
public enum HolidayAction {
  /** New trades risk half as much. */
  HALF_SIZE,
  /** No new trades. */
  PAUSE
}
