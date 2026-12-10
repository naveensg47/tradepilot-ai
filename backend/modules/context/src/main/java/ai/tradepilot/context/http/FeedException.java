package ai.tradepilot.context.http;

/** A public feed could not be read; callers keep their last good data and log a warning. */
public class FeedException extends RuntimeException {

  /**
   * @param message what failed, without secrets
   */
  public FeedException(String message) {
    super(message);
  }

  /**
   * @param message what failed, without secrets
   * @param cause the underlying error
   */
  public FeedException(String message, Throwable cause) {
    super(message, cause);
  }
}
