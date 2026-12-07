package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.MarketDataListener;
import ai.tradepilot.common.exchange.MarketDataStream;
import ai.tradepilot.common.exchange.StreamState;
import java.net.http.WebSocket;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delta Exchange implementation of {@link MarketDataStream}: one WebSocket subscribed to the {@code
 * v2/ticker}, {@code l1_orderbook} and {@code all_trades} channels, kept alive on its own. The fast
 * channels are merged onto the full ticker by a {@link TickerAssembler}, so a listener gets a new
 * {@link Ticker} within milliseconds of a quote change or trade
 * instead of every 5 seconds (ADR-0020).
 *
 * <p>Resilience, as required by TDD section 10:
 *
 * <ul>
 *   <li><b>Heartbeat watchdog.</b> Delta's server heartbeat is enabled on connect. If neither a
 *       tick nor a heartbeat arrives within {@code heartbeatTimeout}, the connection is treated as
 *       dead (a "half-open" TCP connection never reports an error by itself) and replaced.
 *   <li><b>Reconnect with backoff.</b> Every drop schedules a new connection after an exponential,
 *       jittered delay; the counter resets once a connection delivers data again.
 *   <li><b>Stale callbacks are ignored.</b> Each connection gets a generation number. Events from
 *       an older socket (for example a late close after a reconnect) are dropped.
 * </ul>
 *
 * <p>Threads: the JDK client delivers socket events on its own pool; reconnects and the watchdog
 * run on one daemon scheduler thread owned by this class.
 */
@Component
public final class DeltaWebSocketStream implements MarketDataStream {

  private static final Logger log = LoggerFactory.getLogger(DeltaWebSocketStream.class);

  private final WebSocketConnector connector;
  private final DeltaWebSocketProperties properties;
  private final DeltaWsCodec codec;
  private final ReconnectBackoff backoff;
  private final Clock clock;
  private final AtomicInteger generation = new AtomicInteger();
  private final TickerAssembler assembler = new TickerAssembler();

  private volatile StreamState state = StreamState.STOPPED;
  private volatile Set<String> symbols = Set.of();
  private volatile MarketDataListener listener;
  private volatile ScheduledExecutorService scheduler;
  private volatile WebSocket socket;
  private volatile Instant lastMessageAt;
  private volatile int failedAttempts;

  /**
   * Spring constructor: connects with the JDK WebSocket client. The stream does not connect until a
   * caller starts it.
   *
   * @param properties REST adapter settings (for the User-Agent)
   * @param webSocketProperties endpoint, timeouts and backoff
   * @param jsonMapper application JSON mapper
   * @param clock time source for the heartbeat watchdog
   */
  @Autowired
  public DeltaWebSocketStream(
      DeltaProperties properties,
      DeltaWebSocketProperties webSocketProperties,
      JsonMapper jsonMapper,
      Clock clock) {
    this(
        WebSocketConnector.jdk(webSocketProperties.connectTimeout(), properties.userAgent()),
        webSocketProperties,
        new DeltaWsCodec(jsonMapper),
        new ReconnectBackoff(
            webSocketProperties.initialBackoff(),
            webSocketProperties.maxBackoff(),
            RandomGenerator.getDefault()),
        clock);
    log.info(
        "Delta price stream configured: url={}, heartbeatTimeout={}",
        webSocketProperties.url(),
        webSocketProperties.heartbeatTimeout());
  }

  /**
   * Explicit constructor, used by tests with fake sockets.
   *
   * @param connector opens connections
   * @param properties endpoint, timeouts and backoff
   * @param codec message encoder and decoder
   * @param backoff reconnect delay policy
   * @param clock time source for the heartbeat watchdog
   */
  DeltaWebSocketStream(
      WebSocketConnector connector,
      DeltaWebSocketProperties properties,
      DeltaWsCodec codec,
      ReconnectBackoff backoff,
      Clock clock) {
    this.connector = connector;
    this.properties = properties;
    this.codec = codec;
    this.backoff = backoff;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public String exchangeId() {
    return DeltaExchangeGateway.EXCHANGE_ID;
  }

  /** {@inheritDoc} */
  @Override
  public synchronized void start(Set<String> symbols, MarketDataListener listener) {
    if (state != StreamState.STOPPED) {
      throw new IllegalStateException("Delta stream already started");
    }
    if (symbols.isEmpty()) {
      throw new IllegalArgumentException("at least one symbol is required");
    }
    this.symbols = Collections.unmodifiableSet(new LinkedHashSet<>(symbols));
    this.listener = listener;
    this.failedAttempts = 0;
    this.scheduler =
        Executors.newSingleThreadScheduledExecutor(
            runnable -> Thread.ofPlatform().name("delta-ws").daemon().unstarted(runnable));
    log.info("Starting Delta price stream: url={}, symbols={}", properties.url(), this.symbols);
    changeState(StreamState.CONNECTING);
    scheduler.execute(this::connect);
    long checkMillis = Math.max(100, properties.heartbeatTimeout().toMillis() / 4);
    scheduler.scheduleWithFixedDelay(
        this::checkHeartbeat, checkMillis, checkMillis, TimeUnit.MILLISECONDS);
  }

  /** {@inheritDoc} */
  @Override
  public synchronized void stop() {
    if (state == StreamState.STOPPED) {
      return;
    }
    generation.incrementAndGet();
    changeState(StreamState.STOPPED);
    WebSocket current = socket;
    socket = null;
    if (current != null) {
      current
          .sendClose(WebSocket.NORMAL_CLOSURE, "client stopping")
          .orTimeout(2, TimeUnit.SECONDS)
          .whenComplete((ws, error) -> current.abort());
    }
    scheduler.shutdownNow();
    log.info("Delta price stream stopped");
  }

  /** {@inheritDoc} */
  @Override
  public StreamState state() {
    return state;
  }

  /** Opens a new connection; runs on the scheduler thread. */
  private void connect() {
    if (state == StreamState.STOPPED) {
      return;
    }
    int gen = generation.incrementAndGet();
    log.debug("Connecting to {} (generation {})", properties.url(), gen);
    try {
      connector
          .connect(properties.url(), new Handler(gen))
          .whenComplete((ws, error) -> {
            if (error != null) {
              onDisconnected(gen, "connect failed: " + rootMessage(error));
            }
          });
    } catch (RuntimeException e) {
      onDisconnected(gen, "connect failed: " + rootMessage(e));
    }
  }

  /**
   * Handles any kind of connection loss exactly once per generation and schedules a reconnect.
   *
   * @param gen generation of the connection that was lost
   * @param reason human-readable cause for the log
   */
  private synchronized void onDisconnected(int gen, String reason) {
    if (gen != generation.get() || state == StreamState.STOPPED) {
      log.debug("Ignoring event from stale connection {}: {}", gen, reason);
      return;
    }
    generation.incrementAndGet();
    WebSocket lost = socket;
    socket = null;
    if (lost != null) {
      lost.abort();
    }
    failedAttempts++;
    Duration delay = backoff.delayFor(failedAttempts);
    log.warn(
        "Delta price stream disconnected ({}); reconnect attempt {} in {} ms",
        reason,
        failedAttempts,
        delay.toMillis());
    changeState(StreamState.RECONNECTING);
    scheduler.schedule(this::connect, delay.toMillis(), TimeUnit.MILLISECONDS);
  }

  /** Watchdog: replaces a connection that has gone silent for longer than the timeout. */
  private void checkHeartbeat() {
    Instant last = lastMessageAt;
    if (socket == null || last == null) {
      return;
    }
    Duration silence = Duration.between(last, clock.instant());
    if (silence.compareTo(properties.heartbeatTimeout()) > 0) {
      onDisconnected(generation.get(), "no message for " + silence.toSeconds() + " s");
    }
  }

  /** Dispatches one complete inbound message. */
  private void handle(String text) {
    lastMessageAt = clock.instant();
    switch (codec.decode(text)) {
      case DeltaWsMessage.TickerUpdate update -> {
        markConnected();
        deliver(assembler.onTicker(update.ticker()));
      }
      case DeltaWsMessage.TopOfBook book -> {
        markConnected();
        assembler.onTopOfBook(book).ifPresent(this::deliver);
      }
      case DeltaWsMessage.Trade trade -> {
        markConnected();
        assembler.onTrade(trade).ifPresent(this::deliver);
      }
      case DeltaWsMessage.Heartbeat heartbeat -> log.trace("Delta heartbeat");
      case DeltaWsMessage.Subscribed subscribed -> {
        log.info("Delta subscription confirmed: {} for {}", subscribed.channels(), symbols);
        markConnected();
      }
      case DeltaWsMessage.ServerError error ->
          log.warn("Delta WebSocket error: {}", error.detail());
      case DeltaWsMessage.Ignored ignored ->
          log.debug("Ignoring Delta message: {}", ignored.type());
    }
  }

  /** Passes a tick to the listener, shielding the socket from listener failures. */
  private void deliver(Ticker ticker) {
    try {
      listener.onTicker(ticker);
    } catch (RuntimeException e) {
      log.error("Price listener failed for {}", ticker.symbol(), e);
    }
  }

  /** Marks the stream healthy once data flows, resetting the backoff counter. */
  private void markConnected() {
    if (state != StreamState.CONNECTED && state != StreamState.STOPPED) {
      if (failedAttempts > 0) {
        log.info("Delta price stream reconnected after {} attempt(s)", failedAttempts);
      }
      failedAttempts = 0;
      changeState(StreamState.CONNECTED);
    }
  }

  /** Updates the state and notifies the listener. */
  private void changeState(StreamState next) {
    if (state == next) {
      return;
    }
    log.debug("Delta price stream state {} -> {}", state, next);
    state = next;
    MarketDataListener current = listener;
    if (current != null) {
      try {
        current.onStateChanged(next);
      } catch (RuntimeException e) {
        log.error("Price listener failed on state change to {}", next, e);
      }
    }
  }

  /** Returns the innermost cause's message, which is the useful part of async exceptions. */
  private static String rootMessage(Throwable error) {
    Throwable root = error;
    while (root.getCause() != null && root.getCause() != root) {
      root = root.getCause();
    }
    return root.getClass().getSimpleName() + ": " + root.getMessage();
  }

  /**
   * JDK WebSocket callbacks for one connection generation. Text may arrive in several fragments;
   * they are joined before decoding. {@code request(1)} asks for the next message only after the
   * current one is handled (back-pressure).
   */
  private final class Handler implements WebSocket.Listener {

    private final int gen;
    private final StringBuilder buffer = new StringBuilder();

    /**
     * @param gen connection generation this handler belongs to
     */
    Handler(int gen) {
      this.gen = gen;
    }

    /** Enables heartbeats and subscribes as soon as the handshake succeeds. */
    @Override
    public void onOpen(WebSocket webSocket) {
      if (gen != generation.get()) {
        webSocket.abort();
        return;
      }
      socket = webSocket;
      lastMessageAt = clock.instant();
      log.info("Delta WebSocket connected to {}", properties.url());
      webSocket
          .sendText(codec.enableHeartbeat(), true)
          .thenCompose(ws -> ws.sendText(codec.subscribeMarketData(symbols), true))
          .whenComplete((ws, error) -> {
            if (error != null) {
              onDisconnected(gen, "subscribe failed: " + rootMessage(error));
            }
          });
      webSocket.request(1);
    }

    /** Collects fragments and handles each complete message. */
    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
      if (gen == generation.get()) {
        buffer.append(data);
        if (last) {
          String message = buffer.toString();
          buffer.setLength(0);
          handle(message);
        }
      }
      webSocket.request(1);
      return null;
    }

    /** Any server close is unexpected for a price feed; reconnect. */
    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
      onDisconnected(gen, "closed by server: " + statusCode + " " + reason);
      return null;
    }

    /** Transport errors (reset, TLS, protocol) end this connection; reconnect. */
    @Override
    public void onError(WebSocket webSocket, Throwable error) {
      onDisconnected(gen, "error: " + rootMessage(error));
    }
  }
}
