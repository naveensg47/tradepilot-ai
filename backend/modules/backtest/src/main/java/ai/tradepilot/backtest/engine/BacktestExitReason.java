package ai.tradepilot.backtest.engine;

/** Why a simulated trade ended; the live reasons plus the end of the test (ADR-0027). */
public enum BacktestExitReason {
  /** The original stop-loss was hit. */
  STOP_LOSS,
  /** The take-profit (target 3) was hit. */
  TAKE_PROFIT,
  /** The stop at break-even was hit after target 1. */
  BREAK_EVEN,
  /** The trailing stop was hit. */
  TRAILING_STOP,
  /** Target 1 did not come within the allowed candles. */
  TIME_STOP,
  /** A new setup pointed the other way. */
  EARLY_EXIT,
  /** Still open when the test range ended; closed at the last price. */
  END_OF_TEST
}
