package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeRateLimitedException;
import io.github.resilience4j.core.IntervalBiFunction;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Builds the third-party HTTP pieces of the adapter (RestClient, Resilience4j rate limiter and
 * retry) from {@link DeltaProperties}. Static factories rather than Spring beans: they are private
 * details of {@link DeltaRestClient}, and generic types such as {@code RestClient} or {@code Retry}
 * exposed as beans would clash with other modules' clients later.
 */
final class DeltaHttpPolicies {

  private static final Logger log = LoggerFactory.getLogger(DeltaHttpPolicies.class);

  private DeltaHttpPolicies() {}

  /** Builds the HTTP client with timeouts, base URL and the User-Agent Delta's CDN requires. */
  static RestClient restClient(DeltaProperties properties) {
    return restClient(properties, properties.baseUrl());
  }

  /**
   * Builds the HTTP client for another host with the same timeouts and User-Agent (the real
   * account's host, ADR-0109).
   *
   * @param properties timeouts and User-Agent
   * @param baseUrl the host to call
   * @return the client
   */
  static RestClient restClient(DeltaProperties properties, URI baseUrl) {
    HttpClient httpClient =
        HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(properties.readTimeout());
    return RestClient.builder()
        .requestFactory(factory)
        .baseUrl(baseUrl.toString())
        .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
        .build();
  }

  /** Client-side limiter that keeps us well below Delta's 5-minute weighted quota. */
  static RateLimiter rateLimiter(DeltaProperties properties) {
    return RateLimiter.of(
        "delta",
        RateLimiterConfig.custom()
            .limitForPeriod(properties.requestsPerSecond())
            .limitRefreshPeriod(Duration.ofSeconds(1))
            .timeoutDuration(Duration.ofSeconds(5))
            .build());
  }

  /**
   * Retry policy for idempotent calls: exponential backoff, or the exchange's requested wait on
   * HTTP 429. Only exceptions flagged retryable are retried.
   */
  static Retry retry(DeltaProperties properties) {
    long baseMillis = properties.initialBackoff().toMillis();
    IntervalBiFunction<Object> interval =
        (attempt, outcome) -> {
          if (outcome.isLeft()
              && outcome.getLeft() instanceof ExchangeRateLimitedException limited
              && !limited.retryAfter().isZero()) {
            return limited.retryAfter().toMillis();
          }
          return baseMillis * (1L << Math.min(attempt - 1, 10));
        };
    RetryConfig config =
        RetryConfig.custom()
            .maxAttempts(properties.maxAttempts())
            .intervalBiFunction(interval)
            .retryOnException(e -> e instanceof ExchangeException ex && ex.isRetryable())
            .build();
    Retry retry = Retry.of("delta", config);
    retry
        .getEventPublisher()
        .onRetry(event ->
            log.warn(
                "Retrying Delta call (attempt {}) in {} ms: {}",
                event.getNumberOfRetryAttempts(),
                event.getWaitInterval().toMillis(),
                event.getLastThrowable() == null ? "-" : event.getLastThrowable().getMessage()));
    return retry;
  }
}
