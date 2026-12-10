package ai.tradepilot.execution.manager;

/**
 * Which exit rules the manager follows for a trade (ADR-0026, ADR-0031).
 *
 * <p>A trade made by the trading style's own rules gets the standard plan. A trade made by a
 * strategy adopted from the strategy lab exits the way the strategy was tested: its stop and target
 * stay on the exchange, the stop may move to the entry once, and the trade is closed at the
 * strategy's time limit. No partial exit, no trailing stop and no early exit, because the test had
 * none of them.
 */
public enum ExitPlan {
  /** Partial exit at target 1, stop to break-even, trailing stop, time stop before target 1. */
  STANDARD,
  /** Stop and target stay as placed; closed at the strategy's time limit. */
  FIXED,
  /** As {@link #FIXED}, and the stop moves to the entry once target 1 (the trigger) is reached. */
  FIXED_BREAK_EVEN;

  /** Returns {@code true} for the plans of adopted strategies. */
  public boolean fixed() {
    return this != STANDARD;
  }
}
