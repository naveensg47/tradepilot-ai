package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.MarketDataStream;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Spring wiring for live prices. Disabled with {@code tradepilot.marketdata.live.enabled=false},
 * for example in tests that must not open a WebSocket.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LivePriceProperties.class)
@ConditionalOnProperty(
    prefix = "tradepilot.marketdata.live",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class LivePriceConfiguration {

  /** Redis-backed latest-price cache. */
  @Bean
  LatestPriceStore latestPriceStore(
      StringRedisTemplate redis, JsonMapper jsonMapper, LivePriceProperties properties) {
    return new RedisLatestPriceStore(redis, jsonMapper, properties.cacheTtl());
  }

  /** Read and write side of live prices. */
  @Bean
  LivePriceService livePriceService(
      LatestPriceStore store,
      ExchangeGateway exchange,
      ApplicationEventPublisher events,
      LivePriceProperties properties,
      Clock clock) {
    return new LivePriceService(store, exchange, events, properties, clock);
  }

  /** Lifecycle that connects the exchange stream to the service. */
  @Bean
  LivePriceFeed livePriceFeed(MarketDataStream stream, LivePriceService service) {
    return new LivePriceFeed(stream, service);
  }
}
