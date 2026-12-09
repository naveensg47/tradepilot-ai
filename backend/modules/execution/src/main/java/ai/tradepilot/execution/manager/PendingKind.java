package ai.tradepilot.execution.manager;

/** What a manager order whose answer was lost was meant to do. */
public enum PendingKind {
  /** Take part of the position off at target 1. */
  PARTIAL,
  /** Close the whole position. */
  EXIT
}
