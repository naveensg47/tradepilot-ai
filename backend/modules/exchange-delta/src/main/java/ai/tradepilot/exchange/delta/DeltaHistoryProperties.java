package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where long candle history for research comes from, bound from {@code
 * tradepilot.exchange.delta-history.*} (Phase 3c, ADR-0029).
 *
 * <p>The default is Delta India's real-market API, called without a key: candle history is public,
 * it goes back much further than the testnet's, and it is the market the strategies are meant for.
 * Nothing is ever traded through this client.
 *
 * @param baseUrl REST base URL of the history source
 * @param userAgent User-Agent header; Delta's CDN rejects requests without one
 * @param connectTimeout TCP connect timeout
 * @param readTimeout response timeout
 * @param requestsPerSecond client-side rate limit; kept low because a backfill sends many pages
 */
@ConfigurationProperties("tradepilot.exchange.delta-history")
public record DeltaHistoryProperties(
    @DefaultValue("https://api.india.delta.exchange") URI baseUrl,
    @DefaultValue("TradePilotAI/0.1") String userAgent,
    @DefaultValue("5s") Duration connectTimeout,
    @DefaultValue("20s") Duration readTimeout,
    @DefaultValue("4") int requestsPerSecond) {

  /** Validates the rate limit at startup. */
  public DeltaHistoryProperties {
    if (requestsPerSecond < 1) {
      throw new IllegalArgumentException("requestsPerSecond must be >= 1");
    }
  }

  /**
   * The same settings in the adapter's own shape, with no key (history is public) and three
   * attempts per page.
   *
   * @return adapter properties for an unsigned client
   */
  DeltaProperties asAdapterProperties() {
    return new DeltaProperties(
        baseUrl,
        "",
        "",
        userAgent,
        connectTimeout,
        readTimeout,
        3,
        Duration.ofSeconds(1),
        requestsPerSecond,
        "mark_price");
  }
}
