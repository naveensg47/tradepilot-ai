package ai.tradepilot.backtest.aitest;

/** Where a test on past markets stands (ADR-0137). */
public enum AiTestStatus {
  /** Loading candles and drawing the moments. */
  PREPARING,
  /** Asking the AI, or waiting for budget. */
  RUNNING,
  /** Every question was answered, or its money was used up. */
  DONE,
  /** Stopped by the user. */
  STOPPED,
  /** Could not go on. */
  FAILED;

  /** Whether the test still has work to do. */
  public boolean active() {
    return this == PREPARING || this == RUNNING;
  }
}
