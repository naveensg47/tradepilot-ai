package ai.tradepilot.risk.discipline;

/**
 * Discipline state of one account (HLD diagram "Discipline states"). Only {@link #ACTIVE} may open
 * new trades; open trades keep their exchange stops in every state. When several apply, the
 * strongest is shown, in the order below from strongest to weakest.
 */
public enum DisciplineState {
  /** Kill switch pressed: everything closed, no trading until a resume takes effect at reset. */
  KILLED,
  /** Daily loss limit or trade count reached: no new trades until the next daily reset. */
  LOCKED_FOR_DAY,
  /** Prices lag or stopped (latency watchdog): resumes by itself after 30 s healthy. */
  PAUSED,
  /** A high-impact event is close: no new entries in the window around it. */
  BLACKOUT,
  /** Losses in a row: a break before the next trade. */
  COOLDOWN,
  /** Trading allowed. */
  ACTIVE
}
