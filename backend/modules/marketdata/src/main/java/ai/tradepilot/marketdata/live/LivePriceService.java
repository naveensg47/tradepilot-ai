package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.MarketDataListener;
import ai.tradepilot.common.exchange.StreamState;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Owns the live prices of the platform.
 *
 * <p>Write side: listens to the exchange stream ({@link MarketDataListener}), caches every tick in
 * the {@link LatestPriceStore} and republishes it as a {@link TickerUpdatedEvent}, so consumers
 * depend on this module rather than on the exchange adapter. Read side: answers "what is the price
 * now, and can I trust it?" for the API and, later, the signal tracker.
 */
@Service
@ConditionalOnLivePricesEnabled
public class LivePriceService implements MarketDataListener {

  private static final Logger log = LoggerFactory.getLogger(LivePriceService.class);

  private final LatestPriceStore store;
  private final ExchangeGateway exchange;
  private final ApplicationEventPublisher events;
  private final LivePriceProperties properties;
  private final Clock clock;

  private volatile PriceFeedStatus status;

  /**
   * @param store latest-price cache
   * @param exchange REST gateway, used to seed prices before the stream delivers
   * @param events Spring event publisher
   * @param properties live price settings
   * @param clock time source
   */
  public LivePriceService(
      LatestPriceStore store,
      ExchangeGateway exchange,
      ApplicationEventPublisher events,
      LivePriceProperties properties,
      Clock clock) {
    this.store = store;
    this.exchange = exchange;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
    this.status = new PriceFeedStatus(StreamState.STOPPED, clock.instant(), null);
  }

  /**
   * Publishes the tick, then caches it. Publishing first means in-process consumers (the trade
   * manager later, the UI stream now) never wait for the Redis round trip. A Redis failure is
   * logged but does not stop the feed, so the app stays live even if the cache is briefly down.
   */
  @Override
  public void onTicker(Ticker ticker) {
    log.trace(
        "Tick {} last={} bid={} ask={}",
        ticker.symbol(),
        ticker.lastPrice(),
        ticker.bestBid(),
        ticker.bestAsk());
    status = new PriceFeedStatus(status.state(), status.since(), clock.instant());
    events.publishEvent(new TickerUpdatedEvent(ticker));
    try {
      store.save(ticker);
    } catch (DataAccessException e) {
      log.warn("Could not cache price of {}: {}", ticker.symbol(), e.getMessage());
    }
  }

  /** Records the new connection state and publishes it. */
  @Override
  public void onStateChanged(StreamState state) {
    PriceFeedStatus next = new PriceFeedStatus(state, clock.instant(), status.lastTickAt());
    status = next;
    if (state == StreamState.CONNECTED || state == StreamState.STOPPED) {
      log.info("Live price feed {}", state);
    } else {
      log.debug("Live price feed {}", state);
    }
    events.publishEvent(new PriceFeedStatusChangedEvent(next));
  }

  /**
   * Fetches one REST snapshot per symbol so readers have a price before the first tick arrives.
   * Symbols that already have a fresh price (the stream was faster) are skipped, so an older REST
   * snapshot never overwrites a newer tick. Failures are logged per symbol; the stream fills in.
   */
  public void seedFromRest() {
    for (String symbol : properties.symbols()) {
      if (hasFreshPrice(symbol)) {
        log.debug("Skipping REST seed of {}: stream already delivered", symbol);
        continue;
      }
      try {
        onTicker(exchange.getTicker(symbol));
        log.info("Seeded price of {} from REST", symbol);
      } catch (ExchangeException e) {
        log.warn("Could not seed price of {} from REST: {}", symbol, e.getMessage());
      } catch (RuntimeException e) {
        log.warn("Could not seed price of {} from REST", symbol, e);
      }
    }
  }

  /**
   * Returns the latest price of one symbol.
   *
   * @param symbol instrument symbol
   * @return the price with its staleness flag, or empty if nothing is cached
   */
  public Optional<LivePrice> latest(String symbol) {
    return store.find(symbol).map(this::toLivePrice);
  }

  /** Returns the latest price of every followed symbol that has one, in configured order. */
  public List<LivePrice> latestAll() {
    return store.findAll(properties.symbols()).stream().map(this::toLivePrice).toList();
  }

  /** Returns the followed symbols. */
  public List<String> symbols() {
    return properties.symbols();
  }

  /** Returns the current feed status. */
  public PriceFeedStatus status() {
    return status;
  }

  /**
   * Flags a ticker stale when its exchange timestamp is missing or older than {@code staleAfter}.
   *
   * @param ticker snapshot to check
   * @return {@code true} if callers must not rely on it
   */
  public boolean isStale(Ticker ticker) {
    Instant at = ticker.timestamp();
    return at == null
        || Duration.between(at, clock.instant()).compareTo(properties.staleAfter()) > 0;
  }

  /** Returns whether a non-stale price is cached; a cache failure counts as "no". */
  private boolean hasFreshPrice(String symbol) {
    try {
      return store.find(symbol).filter(t -> !isStale(t)).isPresent();
    } catch (DataAccessException e) {
      return false;
    }
  }

  /** Wraps a ticker with its staleness flag. */
  private LivePrice toLivePrice(Ticker ticker) {
    return new LivePrice(ticker, isStale(ticker));
  }
}
