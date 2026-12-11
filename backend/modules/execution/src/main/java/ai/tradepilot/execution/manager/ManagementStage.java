package ai.tradepilot.execution.manager;

/** Where an open trade stands in the trade manager's plan (ADR-0026). */
public enum ManagementStage {
  /** Entry filled; waiting for target 1, with the time stop running. */
  INITIAL,
  /** Target 1 reached: part taken off (when the size allows) and the stop moved to break-even. */
  BREAK_EVEN,
  /** The stop follows the price at a fixed ATR distance, moved at each candle close. */
  TRAILING,
  /**
   * Target 2 reached (ADR-0041): a second part banked and the stop locked at target 1 or better;
   * the rest trails closer toward target 3, which waits on the exchange.
   */
  SECURED,
  /** A market order to close the position was sent; reconciliation records the close. */
  EXITING
}
