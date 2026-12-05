package ai.tradepilot.common.exchange;

/**
 * Authentication or authorisation failed: bad key, bad signature, expired signature or IP not
 * whitelisted. Never retryable without operator action.
 */
public class ExchangeAuthException extends ExchangeException {

  /**
   * @param message description
   * @param errorCode exchange error code
   */
  public ExchangeAuthException(String message, String errorCode) {
    super(message, errorCode, false, null);
  }
}
