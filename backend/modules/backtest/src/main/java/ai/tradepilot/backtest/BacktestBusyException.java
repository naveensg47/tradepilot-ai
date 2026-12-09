package ai.tradepilot.backtest;

/** Another backtest is running; runs are one at a time so a replay never slows live trading. */
public class BacktestBusyException extends RuntimeException {

  /** Creates the exception with a plain-language message. */
  public BacktestBusyException() {
    super("Another backtest is running. Try again in a few seconds.");
  }
}
