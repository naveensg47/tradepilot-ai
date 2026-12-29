package ai.tradepilot.backtest.aitest;

/** A test of the AI is already running; only one runs at a time (ADR-0137). */
public class AiTestBusyException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Creates the exception with a message for the user. */
  public AiTestBusyException() {
    super("A test is already running. Stop it or wait until it is done.");
  }
}
