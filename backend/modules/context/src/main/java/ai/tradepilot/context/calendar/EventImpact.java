package ai.tradepilot.context.calendar;

/** How much a scheduled event is expected to move prices. Only {@link #HIGH} starts a blackout. */
public enum EventImpact {
  /** Rate decisions, CPI, jobs reports: no new entries around it. */
  HIGH,
  /** Shown for context only. */
  MEDIUM,
  /** Shown for context only. */
  LOW
}
