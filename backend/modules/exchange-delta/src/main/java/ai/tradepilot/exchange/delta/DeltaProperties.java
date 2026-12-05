package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration for the Delta Exchange adapter, bound from {@code tradepilot.exchange.delta.*}.
 *
 * <p>API key and secret come from environment variables (never from committed files). They are
 * optional in Phase 0: public market-data endpoints work without them.
 *
 * @param baseUrl REST base URL; defaults to the India testnet
 * @param apiKey API key, may be blank when only public endpoints are used
 * @param apiSecret API secret, may be blank when only public endpoints are used
 * @param userAgent User-Agent header; Delta's CDN rejects requests without one
 * @param connectTimeout TCP connect timeout
 * @param readTimeout response timeout
 * @param maxAttempts total attempts for idempotent requests (1 disables retries)
 * @param initialBackoff first retry delay; doubles on each attempt
 * @param requestsPerSecond client-side rate limit across all calls
 * @param bracketStopTriggerMethod price used to trigger bracket stops ({@code mark_price}, {@code
 *     last_traded_price} or {@code spot_price})
 */
@ConfigurationProperties("tradepilot.exchange.delta")
public record DeltaProperties(
    @DefaultValue("https://cdn-ind.testnet.deltaex.org") URI baseUrl,
    String apiKey,
    String apiSecret,
    @DefaultValue("TradePilotAI/0.1") String userAgent,
    @DefaultValue("5s") Duration connectTimeout,
    @DefaultValue("10s") Duration readTimeout,
    @DefaultValue("3") int maxAttempts,
    @DefaultValue("500ms") Duration initialBackoff,
    @DefaultValue("10") int requestsPerSecond,
    @DefaultValue("mark_price") String bracketStopTriggerMethod) {

  /** Validates numeric limits at startup so misconfiguration fails fast. */
  public DeltaProperties {
    if (maxAttempts < 1) {
      throw new IllegalArgumentException("maxAttempts must be >= 1");
    }
    if (requestsPerSecond < 1) {
      throw new IllegalArgumentException("requestsPerSecond must be >= 1");
    }
  }

  /** Returns the credentials held by these properties. */
  public DeltaCredentials credentials() {
    return new DeltaCredentials(apiKey, apiSecret);
  }

  /** Masks the secret so that properties can be logged safely. */
  @Override
  public String toString() {
    return "DeltaProperties[baseUrl=%s, apiKey=%s, userAgent=%s, maxAttempts=%d, rps=%d]"
        .formatted(
            baseUrl, credentials().maskedApiKey(), userAgent, maxAttempts, requestsPerSecond);
  }
}
