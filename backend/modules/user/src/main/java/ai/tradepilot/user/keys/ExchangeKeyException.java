package ai.tradepilot.user.keys;

/** A request about the saved exchange key that cannot be done; the message is safe to show. */
public class ExchangeKeyException extends RuntimeException {

  /** Why it failed; the web layer maps each to an HTTP status. */
  public enum Reason {
    /** No encryption key is set on the server, so nothing can be stored. */
    UNAVAILABLE,
    /** The key or secret is empty or malformed. */
    INVALID,
    /** Delta refused the key (wrong key, missing permission, or IP not whitelisted). */
    REFUSED
  }

  private final Reason reason;

  /**
   * @param reason why it failed
   * @param message plain-language explanation, never containing the key or secret
   */
  public ExchangeKeyException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  /** Returns why it failed. */
  public Reason reason() {
    return reason;
  }
}
