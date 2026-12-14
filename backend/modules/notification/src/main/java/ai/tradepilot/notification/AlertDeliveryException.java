package ai.tradepilot.notification;

/**
 * An alert could not be delivered. The message is safe to log and show: it never holds the bot
 * token or any other secret.
 */
public class AlertDeliveryException extends RuntimeException {

  /** Whether trying again later may work (network error, rate limit, server error). */
  private final boolean retryable;

  /**
   * @param message what went wrong, without secrets
   * @param retryable whether trying again later may work
   */
  public AlertDeliveryException(String message, boolean retryable) {
    super(message);
    this.retryable = retryable;
  }

  /**
   * @return whether trying again later may work
   */
  public boolean retryable() {
    return retryable;
  }
}
