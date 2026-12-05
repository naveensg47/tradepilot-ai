package ai.tradepilot.common.exchange;

/**
 * Base failure raised by {@link ExchangeGateway} implementations.
 *
 * <p>{@link #isRetryable()} tells callers whether repeating the same idempotent request may succeed
 * (network faults, throttling, exchange 5xx).
 */
public class ExchangeException extends RuntimeException {

  private final String errorCode;
  private final boolean retryable;

  /**
   * @param message human-readable description, never containing secrets
   * @param errorCode exchange error code when available, otherwise a local code
   * @param retryable whether an identical idempotent request may succeed later
   * @param cause underlying cause, may be {@code null}
   */
  public ExchangeException(String message, String errorCode, boolean retryable, Throwable cause) {
    super(message, cause);
    this.errorCode = errorCode;
    this.retryable = retryable;
  }

  /** Returns the exchange or local error code. */
  public String errorCode() {
    return errorCode;
  }

  /** Returns {@code true} if an identical idempotent request may succeed later. */
  public boolean isRetryable() {
    return retryable;
  }
}
