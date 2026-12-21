package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueChangedEvent;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.common.exchange.MarketDataListener;
import ai.tradepilot.common.exchange.RealMarketPriceStream;
import ai.tradepilot.common.exchange.StreamState;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * The real market's newest price per instrument (ADR-0113), the one source that ready-trade
 * triggers and the trade manager judge plans on.
 *
 * <p>Why: the AI plans on real-market candles, but on the testnet the app used to fire entries and
 * stops on the testnet's own price, which drifts several points from the real market. On 2026-12-21
 * two of six losses were stops that only the testnet price reached.
 *
 * <ul>
 *   <li>Real account: the main price feed already is the real market; each of its ticks is passed
 *       on as a {@link RealMarketPriceEvent}.
 *   <li>Testnet: a second socket to the real market ({@link RealMarketPriceStream}) feeds it. While
 *       that socket is silent for longer than {@code stale-after}, the testnet's ticks stand in
 *       (flagged {@code realMarket=false}), so triggers and stops never stop working.
 * </ul>
 *
 * <p>Thread-safe: ticks arrive on socket threads, readers get the newest immutable value.
 */
@Service
@ConditionalOnLivePricesEnabled
public class RealMarketPrices implements MarketDataListener, SmartLifecycle {

  private static final Logger log = LoggerFactory.getLogger(RealMarketPrices.class);

  private final RealMarketPriceStream stream;
  private final ObjectProvider<ExchangeVenueSource> venues;
  private final ApplicationEventPublisher events;
  private final LivePriceProperties live;
  private final RealMarketPriceSettings settings;
  private final Clock clock;
  private final Map<String, Stamped> prices = new ConcurrentHashMap<>();
  private final Map<String, Boolean> onFallback = new ConcurrentHashMap<>();
  private volatile boolean running;

  /**
   * @param stream the real market's socket
   * @param venues which Delta account is in use
   * @param events publishes {@link RealMarketPriceEvent}
   * @param live the instruments
   * @param settings on/off and how old a price may be
   * @param clock time source
   */
  public RealMarketPrices(
      RealMarketPriceStream stream,
      ObjectProvider<ExchangeVenueSource> venues,
      ApplicationEventPublisher events,
      LivePriceProperties live,
      RealMarketPriceSettings settings,
      Clock clock) {
    this.stream = stream;
    this.venues = venues;
    this.events = events;
    this.live = live;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * The newest real-market price, when it is fresh. On the testnet with the real socket silent this
   * is empty, and callers fall back to the exchange's price.
   *
   * @param symbol instrument
   * @return the price, or empty when none is fresh
   */
  public Optional<BigDecimal> fresh(String symbol) {
    Stamped s = prices.get(symbol);
    if (s == null || age(s).compareTo(settings.staleAfter()) > 0) {
      return Optional.empty();
    }
    return Optional.of(s.price());
  }

  /**
   * Whether the real market's own socket is needed now: on, and trading on the testnet.
   *
   * @return {@code true} on the testnet with the feature on
   */
  public boolean separateFeed() {
    return settings.enabled() && venue() == ExchangeVenue.TESTNET;
  }

  /**
   * A tick of the real market's socket.
   *
   * @param ticker the tick
   */
  @Override
  public void onTicker(Ticker ticker) {
    BigDecimal price = priceOf(ticker);
    if (ticker.symbol() == null || price == null) {
      return;
    }
    Instant now = clock.instant();
    prices.put(ticker.symbol(), new Stamped(price, now));
    if (onFallback.remove(ticker.symbol()) != null) {
      log.info(
          "{}: real-market prices are back; triggers and stops use them again", ticker.symbol());
    }
    events.publishEvent(new RealMarketPriceEvent(ticker.symbol(), price, now, true));
  }

  /**
   * Logs the real market socket's state.
   *
   * @param state new state
   */
  @Override
  public void onStateChanged(StreamState state) {
    if (state == StreamState.CONNECTED) {
      log.info("Real-market price socket {}", state);
    } else {
      log.debug("Real-market price socket {}", state);
    }
  }

  /**
   * A tick of the main feed. On the real account it is the real market's price. On the testnet it
   * is used only while the real socket is silent.
   *
   * @param event the main feed's tick
   */
  @EventListener
  public void onExchangeTicker(TickerUpdatedEvent event) {
    Ticker t = event.ticker();
    BigDecimal price = priceOf(t);
    if (t.symbol() == null || price == null) {
      return;
    }
    Instant now = clock.instant();
    if (!separateFeed()) {
      // Real account: this is the real market. Feature off on the testnet: the old behaviour.
      boolean real = venue() == ExchangeVenue.LIVE;
      if (real) {
        prices.put(t.symbol(), new Stamped(price, now));
      }
      events.publishEvent(new RealMarketPriceEvent(t.symbol(), price, now, real));
      return;
    }
    if (fresh(t.symbol()).isPresent()) {
      return;
    }
    if (onFallback.putIfAbsent(t.symbol(), Boolean.TRUE) == null) {
      log.warn(
          "{}: no real-market price for over {}; using the testnet price until it returns",
          t.symbol(),
          settings.staleAfter());
    }
    events.publishEvent(new RealMarketPriceEvent(t.symbol(), price, now, false));
  }

  /**
   * Opens or closes the real market's socket when the Delta account is switched.
   *
   * @param event the switch
   */
  @EventListener
  public synchronized void onVenueChanged(ExchangeVenueChangedEvent event) {
    if (!running) {
      return;
    }
    prices.clear();
    onFallback.clear();
    if (separateFeed()) {
      openSocket();
    } else {
      stream.stop();
      log.info("Real account in use: its own price feed is the real market; second socket closed");
    }
  }

  /** {@inheritDoc} */
  @Override
  public synchronized void start() {
    running = true;
    if (separateFeed()) {
      openSocket();
    } else if (!settings.enabled()) {
      log.info("Real-market prices are off: testnet triggers and stops use testnet prices");
    }
  }

  /** {@inheritDoc} */
  @Override
  public synchronized void stop() {
    running = false;
    stream.stop();
  }

  /** {@inheritDoc} */
  @Override
  public boolean isRunning() {
    return running;
  }

  /** Starts the real socket unless it is already running. */
  private void openSocket() {
    if (stream.state() != StreamState.STOPPED) {
      return;
    }
    try {
      stream.start(new LinkedHashSet<>(live.symbols()), this);
    } catch (RuntimeException e) {
      log.error("Could not open the real-market price socket; testnet prices stand in", e);
    }
  }

  /** The account in use; the testnet when nothing decides. */
  private ExchangeVenue venue() {
    ExchangeVenueSource s = venues.getIfAvailable();
    ExchangeVenue v = s == null ? null : s.current();
    return v == null ? ExchangeVenue.TESTNET : v;
  }

  /** How old a stored price is. */
  private Duration age(Stamped s) {
    return Duration.between(s.at(), clock.instant());
  }

  /** Mark price (what exchange stops trigger on), else the last trade. */
  private static BigDecimal priceOf(Ticker t) {
    return t.markPrice() != null ? t.markPrice() : t.lastPrice();
  }

  /**
   * A price and when it arrived.
   *
   * @param price the price
   * @param at arrival time
   */
  private record Stamped(BigDecimal price, Instant at) {}
}
