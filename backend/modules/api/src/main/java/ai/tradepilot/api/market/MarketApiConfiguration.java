package ai.tradepilot.api.market;

import ai.tradepilot.marketdata.live.LivePriceService;
import java.time.Duration;
import java.util.concurrent.Executors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Wires the SSE hub behind the market endpoints. Like {@link MarketController}, it exists only when
 * live prices are enabled, because it reads from {@link LivePriceService}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    prefix = "tradepilot.marketdata.live",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class MarketApiConfiguration {

  /**
   * Streams stay open for 30 minutes; the browser's EventSource then reconnects by itself and gets
   * a fresh snapshot, which also cleans up streams whose client vanished silently.
   */
  static final Duration STREAM_TIMEOUT = Duration.ofMinutes(30);

  /** SSE hub with one daemon sender thread. Closed on shutdown via {@code close()}. */
  @Bean
  PriceStreamBroadcaster priceStreamBroadcaster(LivePriceService prices) {
    return new PriceStreamBroadcaster(
        prices,
        () -> new SseEmitter(STREAM_TIMEOUT.toMillis()),
        Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().name("sse-sender").daemon().unstarted(runnable)));
  }
}
