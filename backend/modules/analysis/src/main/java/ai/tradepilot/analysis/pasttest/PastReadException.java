package ai.tradepilot.analysis.pasttest;

/** A group of past questions could not be sent or fetched (ADR-0137). */
public class PastReadException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Whether the provider may have accepted, and may bill, the questions anyway. */
  private final boolean maybeSent;

  /**
   * @param message why, in plain words without the provider's text
   * @param maybeSent {@code true} when the questions may have arrived and may be billed
   * @param cause the original error
   */
  public PastReadException(String message, boolean maybeSent, Throwable cause) {
    super(message, cause);
    this.maybeSent = maybeSent;
  }

  /** Returns {@code true} when the questions may have arrived and may be billed. */
  public boolean maybeSent() {
    return maybeSent;
  }
}
