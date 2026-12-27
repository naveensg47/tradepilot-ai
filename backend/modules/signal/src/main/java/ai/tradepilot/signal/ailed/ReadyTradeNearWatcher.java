package ai.tradepilot.signal.ailed;

import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Notices when the live price comes near a waiting trade (ADR-0152) and publishes {@link
 * ReadyTradeNearEvent}, so the trader can watch the entry. It only reads the book: arming, firing
 * and dropping trades stay with {@link ReadyTradeWatcher}, and it judges the same real-market
 * price.
 *
 * <p>Runs many times a second, so it looks only at the in-memory book. Three limits keep the phone
 * quiet: the price must have covered at least half the way since the trade was armed (a trade armed
 * close to the price says nothing at once), a market stays quiet for a while after a heads-up, and
 * a market has a daily maximum. The limits live in memory; a restart starts them afresh.
 */
@Component
public class ReadyTradeNearWatcher {

  private static final Logger log = LoggerFactory.getLogger(ReadyTradeNearWatcher.class);

  /** Share of the way from the arming price to the trigger that may be left. */
  static final double MAX_WAY_LEFT = 0.5;

  private static final Duration DAY = Duration.ofHours(24);

  private final ReadyTradeBook book;
  private final ReadyTradeNearSettings settings;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** Times of the heads-ups of the last 24 hours per market, oldest first. */
  private final Map<String, Deque<Instant>> sent = new HashMap<>();

  /**
   * @param book the waiting trades
   * @param settings how near, and how often
   * @param events event publisher
   * @param clock time source
   */
  public ReadyTradeNearWatcher(
      ReadyTradeBook book,
      ReadyTradeNearSettings settings,
      ApplicationEventPublisher events,
      Clock clock) {
    this.book = book;
    this.settings = settings;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Checks the instrument's waiting trades against the new price.
   *
   * @param event the price update
   */
  @EventListener
  public void onPrice(RealMarketPriceEvent event) {
    if (event.symbol() == null || event.price() == null) {
      return;
    }
    double price = event.price().doubleValue();
    Instant now = clock.instant();
    Optional<ArmedTrade> nearest =
        book.waiting(event.symbol()).stream()
            .filter(t -> now.isBefore(t.expiresAt()) && near(t, price))
            .min(Comparator.comparingDouble(t -> Math.abs(t.idea().trigger() - price)));
    if (nearest.isEmpty() || !allowed(event.symbol(), now)) {
      return;
    }
    ArmedTrade trade = nearest.get();
    log.info(
        "{} at {} is near waiting trade #{} ({} at {})",
        trade.symbol(),
        price,
        trade.id(),
        trade.idea().direction(),
        trade.idea().trigger());
    events.publishEvent(new ReadyTradeNearEvent(trade, price, now));
  }

  /**
   * Whether the price is near the trigger without having reached it, and got there by moving:
   * within the set number of average ranges, with at most half of the first distance left.
   */
  private boolean near(ArmedTrade t, double price) {
    if (t.triggeredBy(price)) {
      return false;
    }
    double left = Math.abs(t.idea().trigger() - price);
    double atArming = Math.abs(t.idea().trigger() - t.priceAtArming());
    return left <= settings.withinRanges() * t.atr() && left <= MAX_WAY_LEFT * atArming;
  }

  /** Claims one heads-up for the market, unless it is still quiet or had its daily maximum. */
  private synchronized boolean allowed(String symbol, Instant now) {
    Deque<Instant> times = sent.computeIfAbsent(symbol, s -> new ArrayDeque<>());
    while (!times.isEmpty() && !times.peekFirst().isAfter(now.minus(DAY))) {
      times.removeFirst();
    }
    boolean quiet = !times.isEmpty() && now.isBefore(times.peekLast().plus(settings.quietFor()));
    if (quiet || times.size() >= settings.maxPerDay()) {
      return false;
    }
    times.addLast(now);
    return true;
  }
}
