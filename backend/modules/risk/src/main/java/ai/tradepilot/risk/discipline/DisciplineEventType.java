package ai.tradepilot.risk.discipline;

/** Kinds of rows in the discipline event log. */
public enum DisciplineEventType {
  /** The account entered a new {@link DisciplineState}; the reason names why. */
  STATE_CHANGED,
  /** The kill switch was pressed. */
  KILL,
  /** The user asked to trade again after a kill; it takes effect at the next reset. */
  RESUME_REQUESTED,
  /** A requested resume took effect at the reset. */
  RESUMED,
  /** A limit was made stricter; applied at once. */
  SETTING_TIGHTENED,
  /** A limit was loosened; waiting for the next reset. */
  SETTING_PENDING,
  /** A waiting loosening took effect at the reset. */
  SETTING_APPLIED,
  /** A waiting loosening was withdrawn or replaced. */
  SETTING_CANCELLED,
  /**
   * Today's gain reached the trader's good-day level, so the rest of the day trades at half size
   * (ADR-0072). Written once a day; it keeps the half size even if a later trade gives some back.
   */
  GOOD_DAY_PROTECTED,
  /**
   * The realised balance fell the trader's drawdown-brake share below its best level, so new trades
   * risk half as much until half of the fall is won back (ADR-0110).
   */
  RECOVERY_MODE_ON,
  /** Half of the fall was won back: Recovery mode ended and full size is back (ADR-0110). */
  RECOVERY_MODE_OFF
}
