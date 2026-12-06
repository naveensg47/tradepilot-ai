package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeRateLimitedException;
import ai.tradepilot.common.exchange.MarketDataStream;
import io.github.resilience4j.core.IntervalBiFunction;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Spring wiring for the Delta Exchange adapter. Exposes two beans, the {@link ExchangeGateway}
 * (REST) and the {@link MarketDataStream} (WebSocket); everything else is an implementation detail
 * of this module.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({DeltaProperties.class, DeltaWebSocketProperties.class})
public class DeltaExchangeConfiguration {

  private static final Logger log = LoggerFactory.getLogger(DeltaExchangeConfiguration.class);

  /**
   * Creates the gateway with its HTTP client, signer, rate limiter and retry policy.
   *
   * @param properties adapter configuration
   * @param jsonMapper application JSON mapper
   * @param clock application clock
   * @return the Delta gateway
   */
  @Bean
  public ExchangeGateway deltaExchangeGateway(
      DeltaProperties properties, JsonMapper jsonMapper, Clock clock) {
    DeltaCredentials credentials = properties.credentials();
    log.info(
        "Delta adapter configured: baseUrl={}, apiKey={}, signedCalls={}",
        properties.baseUrl(),
        credentials.maskedApiKey(),
        credentials.isConfigured() ? "enabled" : "disabled");
    DeltaRestClient restClient =
        new DeltaRestClient(
            restClient(properties),
            new DeltaSigner(credentials, clock),
            jsonMapper,
            rateLimiter(properties),
            retry(properties));
    return new DeltaExchangeGateway(restClient, properties);
  }

  /**
   * Creates the live price stream. It does not connect until a caller starts it.
   *
   * @param properties REST adapter configuration (for the User-Agent)
   * @param webSocketProperties WebSocket endpoint, timeouts and backoff
   * @param jsonMapper application JSON mapper
   * @param clock application clock
   * @return the Delta stream
   */
  @Bean
  public MarketDataStream deltaMarketDataStream(
      DeltaProperties properties,
      DeltaWebSocketProperties webSocketProperties,
      JsonMapper jsonMapper,
      Clock clock) {
    log.info(
        "Delta price stream configured: url={}, heartbeatTimeout={}",
        webSocketProperties.url(),
        webSocketProperties.heartbeatTimeout());
    return new DeltaWebSocketStream(
        WebSocketConnector.jdk(webSocketProperties.connectTimeout(), properties.userAgent()),
        webSocketProperties,
        new DeltaWsCodec(jsonMapper),
        new ReconnectBackoff(
            webSocketProperties.initialBackoff(),
            webSocketProperties.maxBackoff(),
            RandomGenerator.getDefault()),
        clock);
  }

  /** Builds the HTTP client with timeouts, base URL and the User-Agent Delta's CDN requires. */
  static RestClient restClient(DeltaProperties properties) {
    HttpClient httpClient =
        HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
    factory.setReadTimeout(properties.readTimeout());
    return RestClient.builder()
        .requestFactory(factory)
        .baseUrl(properties.baseUrl().toString())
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
