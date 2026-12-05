package ai.tradepilot.marketdata;

import ai.tradepilot.common.exchange.ExchangeGateway;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Spring wiring for the market data module. Disabled with {@code
 * tradepilot.marketdata.enabled=false}.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MarketDataProperties.class)
@ConditionalOnProperty(
    prefix = "tradepilot.marketdata",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class MarketDataConfiguration {

  /** Candle store backed by PostgreSQL/TimescaleDB. */
  @Bean
  CandleRepository candleRepository(JdbcTemplate jdbcTemplate) {
    return new JdbcCandleRepository(jdbcTemplate);
  }

  /** Candle fetcher that stores only closed candles. */
  @Bean
  CandleIngestor candleIngestor(
      ExchangeGateway exchange, CandleRepository repository, Clock clock) {
    return new CandleIngestor(exchange, repository, clock);
  }

  /** Scheduled candle-close detector. */
  @Bean
  CandleCloseWatcher candleCloseWatcher(
      CandleIngestor ingestor,
      CandleRepository repository,
      ApplicationEventPublisher events,
      MarketDataProperties properties,
      Clock clock) {
    return new CandleCloseWatcher(ingestor, repository, events, properties, clock);
  }
}
