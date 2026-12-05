package ai.tradepilot.common.exchange;

/**
 * The exchange understood the request but refused it, for example insufficient margin or an invalid
 * price. Not retryable.
 */
public class ExchangeRejectedException extends ExchangeException {

  /**
   * @param message description
   * @param errorCode exchange error code such as {@code insufficient_margin}
   */
  public ExchangeRejectedException(String message, String errorCode) {
    super(message, errorCode, false, null);
  }
}
