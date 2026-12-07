package ai.tradepilot.api.market;

import ai.tradepilot.marketdata.live.ConditionalOnLivePricesEnabled;
import ai.tradepilot.marketdata.live.LivePriceService;
import ai.tradepilot.marketdata.live.PriceFeedStatusChangedEvent;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Fans live prices out to every connected browser over server-sent events (SSE), a publish /
 * subscribe hub on top of Spring's in-process events.
 *
 * <p>Why SSE rather than a WebSocket to the browser: data flows one way (server to UI), SSE is
 * plain HTTP that proxies and the Vite dev server pass through, and the browser's {@code
 * EventSource} reconnects on its own. See ADR-0008.
 *
 * <p>All writes go through one single-threaded executor. This keeps the exchange's I/O thread free
 * (a slow browser can never delay the price feed) and keeps events in order per client.
 *
 * <p>Conflation ("latest value wins"): prices can now arrive many times per second (ADR-0021).
 * Ticks wait in a one-slot-per-symbol mailbox until the sender thread is free. When the sender
 * keeps up, every tick goes out at once with no added delay; when it falls behind, older ticks of a
 * symbol are replaced by the newest instead of queueing up, so the browser never sees a backlog of
 * outdated prices. Trading code does not use this path: it listens to {@link TickerUpdatedEvent}
 * directly.
 */
@Component
@ConditionalOnLivePricesEnabled
public class PriceStreamBroadcaster implements AutoCloseable {

  /**
   * Streams stay open for 30 minutes; the browser's EventSource then reconnects by itself and gets
   * a fresh snapshot, which also cleans up streams whose client vanished silently.
   */
  static final Duration STREAM_TIMEOUT = Duration.ofMinutes(30);

  /** Upper bound on open streams; protects the server until authentication arrives. */
  static final int MAX_SUBSCRIBERS = 100;

  private static final Logger log = LoggerFactory.getLogger(PriceStreamBroadcaster.class);

  private final LivePriceService prices;
  private final Supplier<SseEmitter> emitterFactory;
  private final ExecutorService sender;
  private final Set<SseEmitter> emitters = ConcurrentHashMap.newKeySet();
  private final Map<String, TickerView> pendingTicks = new ConcurrentHashMap<>();
  private final AtomicBoolean drainQueued = new AtomicBoolean();

  /**
   * Spring constructor: 30-minute emitters and one daemon sender thread, closed on shutdown by
   * {@link #close()} (Spring calls it because the class is {@link AutoCloseable}).
   *
   * @param prices live price service, for the initial snapshot and staleness
   */
  @Autowired
  public PriceStreamBroadcaster(LivePriceService prices) {
    this(
        prices,
        () -> new SseEmitter(STREAM_TIMEOUT.toMillis()),
        Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().name("sse-sender").daemon().unstarted(runnable)));
  }

  /**
   * Explicit constructor, used by tests.
   *
   * @param prices live price service, for the initial snapshot and staleness
   * @param emitterFactory creates one emitter per subscriber (with its timeout)
   * @param sender single-threaded executor that performs all writes
   */
  public PriceStreamBroadcaster(
      LivePriceService prices, Supplier<SseEmitter> emitterFactory, ExecutorService sender) {
    this.prices = prices;
    this.emitterFactory = emitterFactory;
    this.sender = sender;
  }

  /**
   * Registers a new subscriber and queues the current status and prices for it.
   *
   * @return the emitter that Spring MVC keeps open as the HTTP response
   * @throws ResponseStatusException 503 if too many streams are open
   */
  public SseEmitter subscribe() {
    if (emitters.size() >= MAX_SUBSCRIBERS) {
      log.warn("Rejecting price stream subscriber: {} already open", emitters.size());
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Too many open price streams");
    }
    SseEmitter emitter = emitterFactory.get();
    emitters.add(emitter);
    emitter.onCompletion(() -> remove(emitter, "completed"));
    emitter.onTimeout(() -> remove(emitter, "timed out"));
    emitter.onError(error -> remove(emitter, "error: " + error.getMessage()));
    log.debug("Price stream subscriber added ({} open)", emitters.size());
    sender.execute(() -> sendSnapshot(emitter));
    return emitter;
  }

  /**
   * Queues a price update for every subscriber, replacing a not-yet-sent update of the same symbol.
   *
   * @param event the update
   */
  @EventListener
  public void onTicker(TickerUpdatedEvent event) {
    if (emitters.isEmpty()) {
      return;
    }
    TickerView view = TickerView.from(event.ticker(), prices.isStale(event.ticker()));
    pendingTicks.put(view.symbol(), view);
    if (drainQueued.compareAndSet(false, true)) {
      sender.execute(this::drainTicks);
    }
  }

  /**
   * Forwards a feed status change to every subscriber.
   *
   * @param event the change
   */
  @EventListener
  public void onStatus(PriceFeedStatusChangedEvent event) {
    FeedStatusView view = FeedStatusView.from(event.status(), prices.symbols());
    sender.execute(() -> broadcast("status", view));
  }

  /**
   * Sends an SSE comment every 15 seconds so idle connections are not cut by proxies and dead
   * clients are detected and removed.
   */
  @Scheduled(fixedRate = 15_000, initialDelay = 15_000)
  public void heartbeat() {
    if (!emitters.isEmpty()) {
      sender.execute(
          () -> emitters.forEach(e -> send(e, SseEmitter.event().comment("keep-alive"))));
    }
  }

  /** Returns the number of open streams (for tests and metrics). */
  int subscriberCount() {
    return emitters.size();
  }

  /** Completes all streams and stops the sender on application shutdown. */
  @Override
  public void close() {
    emitters.forEach(SseEmitter::complete);
    emitters.clear();
    sender.shutdownNow();
  }

  /**
   * Sends the newest pending tick of every symbol. Runs on the sender thread. The flag is cleared
   * first, so a tick that arrives while this runs schedules another drain rather than being lost.
   */
  private void drainTicks() {
    drainQueued.set(false);
    for (String symbol : pendingTicks.keySet()) {
      TickerView view = pendingTicks.remove(symbol);
      if (view != null) {
        broadcast("ticker", view);
      }
    }
  }

  /** Sends the status and every cached price to one new subscriber. */
  private void sendSnapshot(SseEmitter emitter) {
    FeedStatusView status = FeedStatusView.from(prices.status(), prices.symbols());
    if (!send(emitter, event("status", status))) {
      return;
    }
    for (var price : prices.latestAll()) {
      if (!send(emitter, event("ticker", TickerView.from(price)))) {
        return;
      }
    }
  }

  /** Sends one named event to all subscribers. */
  private void broadcast(String name, Object data) {
    emitters.forEach(emitter -> send(emitter, event(name, data)));
  }

  /**
   * Writes to one subscriber; a failed write means the browser went away, so it is dropped.
   *
   * @return {@code true} if the write succeeded
   */
  private boolean send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
    try {
      emitter.send(event);
      return true;
    } catch (IOException | IllegalStateException e) {
      remove(emitter, "send failed: " + e.getMessage());
      return false;
    }
  }

  /** Builds a named JSON event. */
  private static SseEmitter.SseEventBuilder event(String name, Object data) {
    return SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON);
  }

  /** Forgets a subscriber. */
  private void remove(SseEmitter emitter, String reason) {
    if (emitters.remove(emitter)) {
      log.debug("Price stream subscriber removed ({}); {} open", reason, emitters.size());
    }
  }
}
