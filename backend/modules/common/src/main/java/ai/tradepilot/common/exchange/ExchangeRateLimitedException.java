package ai.tradepilot.common.exchange;

import java.time.Duration;

/** The exchange throttled the request (HTTP 429). Always retryable after {@link #retryAfter()}. */
public class ExchangeRateLimitedException extends ExchangeException {

  private final Duration retryAfter;

  /**
   * @param message description
   * @param retryAfter time the exchange asked us to wait; {@link Duration#ZERO} if unknown
   */
  public ExchangeRateLimitedException(String message, Duration retryAfter) {
    super(message, "rate_limited", true, null);
    this.retryAfter = retryAfter;
  }

  /** Returns how long to wait before the next request. */
  public Duration retryAfter() {
    return retryAfter;
  }
}
