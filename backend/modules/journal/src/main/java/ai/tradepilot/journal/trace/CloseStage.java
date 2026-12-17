package ai.tradepilot.journal.trace;

/**
 * Where one path from a candle close ended (R11). Each stage is told apart from the others, so "no
 * setup", "the AI passed", "the idea expired", "a safety rule said no", "it failed" and "it filled"
 * never blur into one "no trade".
 */
public enum CloseStage {
  /** Not read: market closed or quiet, too little history, chaotic, no code setup, late close. */
  NOT_READ,
  /** Read, but the AI or the plan rules passed (no setup, low conviction, poor reward...). */
  PASSED,
  /** The read failed: no AI answer (budget, key, error). */
  READ_FAILED,
  /** A trade-map idea still waiting for its trigger. */
  WAITING,
  /** A trade-map idea whose trigger never came before it expired. */
  EXPIRED,
  /** A trade-map idea replaced or cancelled by a newer read, or stopped out first. */
  REPLACED,
  /** A signal no safety check was recorded for (fired but not acted on, or no account checked). */
  NOT_CHECKED,
  /** Allowed in paper mode: followed as a paper trade, no order sent. */
  PAPER,
  /** A safety rule said no (veto codes in the reason). */
  VETOED,
  /** Allowed, but Delta or a last check refused the order. */
  SEND_FAILED,
  /** Sent and still waiting for a fill. */
  SENT,
  /** The entry ended without a fill (expired or cancelled on the exchange). */
  NOT_FILLED,
  /** The entry filled, fully or partly. */
  FILLED
}
