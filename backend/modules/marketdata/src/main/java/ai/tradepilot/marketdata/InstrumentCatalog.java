package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.exchange.ExchangeGateway;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Contract specifications (tick size, contract value) of the followed instruments, cached for an
 * hour because they almost never change. Used to round prices to the tick size, to size positions
 * from the contract value, and by the web UI to format prices.
 */
@Service
@ConditionalOnMarketDataEnabled
public class InstrumentCatalog {

  private static final Logger log = LoggerFactory.getLogger(InstrumentCatalog.class);
  private static final Duration TTL = Duration.ofHours(1);

  private final ExchangeGateway exchange;
  private final MarketDataProperties properties;
  private final Clock clock;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();

  /**
   * @param exchange source of contract specifications
   * @param properties the followed symbols
   * @param clock time source for cache expiry
   */
  public InstrumentCatalog(ExchangeGateway exchange, MarketDataProperties properties, Clock clock) {
    this.exchange = exchange;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Returns the specification of one instrument, from the cache when it is fresh.
   *
   * @param symbol instrument symbol
   * @return the instrument
   * @throws ai.tradepilot.common.exchange.ExchangeException when the exchange cannot be reached and
   *     nothing usable is cached
   */
  public Instrument get(String symbol) {
    Instant now = clock.instant();
    Cached cached = cache.get(symbol);
    if (cached != null && cached.loadedAt().plus(TTL).isAfter(now)) {
      return cached.instrument();
    }
    try {
      Instrument instrument = exchange.getInstrument(symbol);
      cache.put(symbol, new Cached(instrument, now));
      log.debug("Loaded instrument {} tick={}", symbol, instrument.tickSize());
      return instrument;
    } catch (RuntimeException e) {
      if (cached != null) {
        log.warn("Instrument {} refresh failed, using cached copy: {}", symbol, e.getMessage());
        return cached.instrument();
      }
      throw e;
    }
  }

  /** Returns the specifications of all followed instruments, in configuration order. */
  public List<Instrument> all() {
    return properties.symbols().stream().map(this::get).toList();
  }

  /** One cache entry. */
  private record Cached(Instrument instrument, Instant loadedAt) {}
}
