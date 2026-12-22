package ai.tradepilot.signal.ask;

/** A question that is not answered, with a message the trader can read (ADR-0125). */
public class AskRefusedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Why it was refused. */
  public enum Reason {
    /** "Ask the AI" is switched off. */
    OFF,
    /** Another question is being answered. */
    BUSY,
    /** The day's money for questions is used up. */
    LIMIT,
    /** The AI could not answer. */
    UNAVAILABLE
  }

  private final Reason reason;

  /**
   * @param reason why
   * @param message the same in plain words
   */
  public AskRefusedException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  /** Why the question was refused. */
  public Reason reason() {
    return reason;
  }
}
