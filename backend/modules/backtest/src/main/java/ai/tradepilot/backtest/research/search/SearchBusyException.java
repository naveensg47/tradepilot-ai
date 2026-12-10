package ai.tradepilot.backtest.research.search;

/** Thrown when a strategy search is asked for while another one is running. */
public class SearchBusyException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Creates the exception with a message for the trader. */
  public SearchBusyException() {
    super("A strategy search is already running. Wait for it to finish.");
  }
}
