package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Serves candle history for charts. The analysis timeframe is read from the database (already
 * stored, no exchange call); other timeframes the chart offers are fetched from the exchange and
 * cached for 30 seconds, so many open browsers cost one exchange call.
 */
@Service
@ConditionalOnMarketDataEnabled
public class CandleQueryService {

  private static final Logger log = LoggerFactory.getLogger(CandleQueryService.class);
  private static final Duration CACHE_TTL = Duration.ofSeconds(30);

  /** Largest number of candles one request may ask for. */
  public static final int MAX_LIMIT = 1000;

  private final CandleRepository repository;
  private final CandleFeed feed;
  private final MarketDataProperties properties;
  private final Clock clock;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();

  /**
   * @param repository stored candles
   * @param feed source for timeframes that are not stored (the real market by default, ADR-0034)
   * @param properties stored timeframe and followed symbols
   * @param clock time source
   */
  @Autowired
  public CandleQueryService(
      CandleRepository repository, CandleFeed feed, MarketDataProperties properties, Clock clock) {
    this.repository = repository;
    this.feed = feed;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Reads unstored sizes from the trading exchange; for tests written before ADR-0034.
   *
   * @param repository stored candles
   * @param exchange source for timeframes that are not stored
   * @param properties stored timeframe and followed symbols
   * @param clock time source
   */
  public CandleQueryService(
      CandleRepository repository,
      ExchangeGateway exchange,
      MarketDataProperties properties,
      Clock clock) {
    this(repository, CandleFeed.exchangeOnly(exchange), properties, clock);
  }

  /**
   * Returns the newest candles of one instrument, oldest first.
   *
   * @param symbol a followed instrument symbol
   * @param timeframe resolution
   * @param limit number of candles, 1 to {@value #MAX_LIMIT}
   * @return candles; for timeframes fetched from the exchange the last one may still be forming,
   *     and none opens after now
   * @throws IllegalArgumentException if the symbol is not followed or the limit is out of range
   */
  public List<Candle> recent(String symbol, Timeframe timeframe, int limit) {
    if (!properties.symbols().contains(symbol)) {
      throw new IllegalArgumentException("Unknown symbol: " + symbol);
    }
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
    }
    Instant now = clock.instant();
    if (properties.stores(timeframe)) {
      return repository.findLatest(symbol, timeframe, now, limit);
    }
    String key = symbol + "|" + timeframe.code() + "|" + limit;
    Cached cached = cache.get(key);
    if (cached != null && cached.loadedAt().plus(CACHE_TTL).isAfter(now)) {
      return cached.candles();
    }
    Instant to = timeframe.floor(now).plus(timeframe.duration());
    Instant from = to.minus(timeframe.duration().multipliedBy(limit));
    // A feed may answer with a candle that opens after now (clock skew); a chart never shows one.
    List<Candle> candles =
        feed.candles(symbol, timeframe, from, to).stream()
            .filter(c -> !c.openTime().isAfter(now))
            .toList();
    cache.put(key, new Cached(candles, now));
    log.debug("Fetched {} {} {} candle(s) for a chart", candles.size(), symbol, timeframe.code());
    return candles;
  }

  /**
   * Where chart candles come from: stored candles were loaded from the same feed (ADR-0034).
   *
   * @return the analysis candle source
   */
  public AnalysisCandlesSettings.Source source() {
    return feed.source();
  }

  /** One cache entry. */
  private record Cached(List<Candle> candles, Instant loadedAt) {}
}
