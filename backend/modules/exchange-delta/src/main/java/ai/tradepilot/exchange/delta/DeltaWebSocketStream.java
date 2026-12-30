package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueChangedEvent;
import ai.tradepilot.common.exchange.MarketDataListener;
import ai.tradepilot.common.exchange.MarketDataStream;
import ai.tradepilot.common.exchange.ObservedQuote;
import ai.tradepilot.common.exchange.StreamState;
import java.net.URI;
import java.net.http.WebSocket;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delta Exchange implementation of {@link MarketDataStream}: one WebSocket subscribed to the full
 * ticker, best bid/ask and trades channels, kept alive on its own. Channels are subscribed one at a
 * time with fallback names ({@link ChannelSubscriptionPlan}), so a channel Delta refuses never
 * stops the others. The fast channels are merged onto the full ticker by a {@link TickerAssembler},
 * so a listener gets a new {@link Ticker} within milliseconds of a quote change or trade instead of
 * every 5 seconds (ADR-0021).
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
 *
 * <p>Two accounts (ADR-0109): the stream connects to the socket of the Delta account chosen in the
 * app, so live prices, stops and ready trades follow the market that orders go to. When the choice
 * changes, the connection is replaced and channel names are learned again for the new host.
 */
@Component
public final class DeltaWebSocketStream implements MarketDataStream {

  private static final Logger log = LoggerFactory.getLogger(DeltaWebSocketStream.class);

  private final WebSocketConnector connector;
  private final DeltaWebSocketProperties properties;
  private final DeltaWsCodec codec;
  private final ReconnectBackoff backoff;
  private final Clock clock;
  private final Supplier<ExchangeVenue> venue;
  private final DeltaLiveProperties live;
  private final AtomicInteger generation = new AtomicInteger();
  private final TickerAssembler assembler;

  /** Bid and ask seen on the current connection, kept for reports only (ADR-0187). */
  private volatile QuoteWindow quotes;

  private final Object subscriptionLock = new Object();
  private final Set<Class<?>> loggedSamples = ConcurrentHashMap.newKeySet();

  private volatile StreamState state = StreamState.STOPPED;
  private volatile Set<String> symbols = Set.of();
  private volatile MarketDataListener listener;
  private volatile ScheduledExecutorService scheduler;
  private volatile WebSocket socket;
  private volatile Instant lastMessageAt;
  private volatile int failedAttempts;

  // Subscription state of the current connection; guarded by subscriptionLock.
  private ChannelSubscriptionPlan plan;
  private int planGeneration;
  private int subscribeSequence;
  private boolean subscriptionErrorSeen;

  /**
   * Channel names this host accepted, learned by the first connection's probe. Later connections
   * subscribe exactly these in one message. {@code null} until learned, or after Delta refused one
   * of them (names changed), which starts a new probe.
   */
  private volatile List<String> knownChannels;

  /** Exchange-independent time of the last price data (ticker, book or trade) on this socket. */
  private volatile Instant lastDataAt;

  /** Whether price data must flow now (final subscription sent), which arms the data watchdog. */
  private volatile boolean dataExpected;

  /**
   * Spring constructor: connects with the JDK WebSocket client. The stream does not connect until a
   * caller starts it.
   *
   * @param properties REST adapter settings (for the User-Agent)
   * @param webSocketProperties testnet endpoint, timeouts and backoff
   * @param live the real account's socket and channel names (ADR-0109)
   * @param venue which account is in use now
   * @param jsonMapper application JSON mapper
   * @param clock time source for the heartbeat watchdog
   */
  @Autowired
  public DeltaWebSocketStream(
      DeltaProperties properties,
      DeltaWebSocketProperties webSocketProperties,
      DeltaLiveProperties live,
      DeltaVenue venue,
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
        clock,
        venue::current,
        live);
    log.info(
        "Delta price stream configured: testnet={}, real account={}, heartbeatTimeout={}",
        webSocketProperties.url(),
        live.websocketUrl(),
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
    this(
        connector,
        properties,
        codec,
        backoff,
        clock,
        () -> ExchangeVenue.TESTNET,
        DeltaLiveProperties.defaults());
  }

  /**
   * Explicit constructor with the account choice, used by tests of the switch.
   *
   * @param connector opens connections
   * @param properties testnet endpoint, timeouts and backoff
   * @param codec message encoder and decoder
   * @param backoff reconnect delay policy
   * @param clock time source for the heartbeat watchdog
   * @param venue supplies the account in use when a connection opens
   * @param live the real account's socket and channel names
   */
  DeltaWebSocketStream(
      WebSocketConnector connector,
      DeltaWebSocketProperties properties,
      DeltaWsCodec codec,
      ReconnectBackoff backoff,
      Clock clock,
      Supplier<ExchangeVenue> venue,
      DeltaLiveProperties live) {
    this.venue = venue;
    this.live = live;
    this.connector = connector;
    this.properties = properties;
    this.codec = codec;
    this.backoff = backoff;
    this.clock = clock;
    this.assembler = new TickerAssembler(clock, TickerAssembler.DEFAULT_FAST_SOURCE_TTL);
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
    log.info("Starting Delta price stream: url={}, symbols={}", url(), this.symbols);
    changeState(StreamState.CONNECTING);
    scheduler.execute(this::connect);
    long shortest =
        Math.min(properties.heartbeatTimeout().toMillis(), properties.dataTimeout().toMillis());
    long checkMillis = Math.max(100, shortest / 4);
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

  /** {@inheritDoc} */
  @Override
  public Map<String, ObservedQuote> observedQuotes() {
    QuoteWindow current = quotes;
    return current == null
            || current.generation() != generation.get()
            || state != StreamState.CONNECTED
        ? Map.of()
        : current.snapshot();
  }

  /**
   * Moves the stream to the socket of the Delta account just chosen (ADR-0109). Channel names are
   * learned again, because each host accepts its own. Does nothing while stopped; the next start
   * connects to the right socket anyway.
   *
   * @param event the switch
   */
  @EventListener
  public synchronized void onVenueChanged(ExchangeVenueChangedEvent event) {
    if (state == StreamState.STOPPED) {
      return;
    }
    knownChannels = null;
    log.warn(
        "Delta account switched {} -> {}: moving prices to {}", event.from(), event.to(), url());
    restart(generation.get(), "Delta account switched to " + event.to());
  }

  /** The socket of the account in use now. */
  private URI url() {
    return venue.get() == ExchangeVenue.LIVE ? live.websocketUrl() : properties.url();
  }

  /** Best bid/ask channel names of the account in use now. */
  private List<String> topOfBookChannels() {
    return venue.get() == ExchangeVenue.LIVE
        ? live.topOfBookChannels()
        : properties.topOfBookChannels();
  }

  /** Opens a new connection; runs on the scheduler thread. */
  private void connect() {
    if (state == StreamState.STOPPED) {
      return;
    }
    int gen = generation.incrementAndGet();
    ExchangeVenue connectedVenue = venue.get();
    URI target = connectedVenue == ExchangeVenue.LIVE ? live.websocketUrl() : properties.url();
    QuoteWindow window = new QuoteWindow(gen, connectedVenue, symbols);
    quotes = window;
    log.debug("Connecting to {} (generation {})", target, gen);
    try {
      connector
          .connect(target, new Handler(gen, window))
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
      return;
    }
    Instant lastData = lastDataAt;
    if (dataExpected && lastData != null) {
      Duration dataSilence = Duration.between(lastData, clock.instant());
      if (dataSilence.compareTo(properties.dataTimeout()) > 0) {
        // Heartbeats still arrive, so the socket is alive but Delta stopped sending prices:
        // the subscription was lost. A fresh connection resubscribes.
        onDisconnected(
            generation.get(), "connected but no price data for " + dataSilence.toSeconds() + " s");
      }
    }
  }

  /** Dispatches one complete inbound message. */
  private void handle(String text, QuoteWindow window) {
    lastMessageAt = clock.instant();
    DeltaWsMessage message = codec.decode(text);
    logFirstSample(message, text);
    try {
      window.observe(message, lastMessageAt);
    } catch (RuntimeException ignored) {
      log.debug("Quote observation unavailable");
    }
    switch (message) {
      case DeltaWsMessage.TickerUpdate update -> {
        lastDataAt = clock.instant();
        markConnected();
        deliver(assembler.onTicker(update.ticker()));
      }
      case DeltaWsMessage.TopOfBook book -> {
        lastDataAt = clock.instant();
        markConnected();
        assembler.onTopOfBook(book).ifPresent(this::deliver);
      }
      case DeltaWsMessage.MarkPrice mark -> {
        lastDataAt = clock.instant();
        markConnected();
        assembler.onMarkPrice(mark).ifPresent(this::deliver);
      }
      case DeltaWsMessage.Trade trade -> {
        lastDataAt = clock.instant();
        markConnected();
        assembler.onTrade(trade).ifPresent(this::deliver);
      }
      case DeltaWsMessage.Heartbeat heartbeat -> log.trace("Delta heartbeat");
      case DeltaWsMessage.Subscribed subscribed -> onSubscribed(subscribed);
      case DeltaWsMessage.ServerError error -> onServerError(error);
      case DeltaWsMessage.Ignored ignored ->
          log.debug("Ignoring Delta message: {}", ignored.type());
    }
  }

  /**
   * Subscribes the channel names this host already accepted, all in one message, and arms the data
   * watchdog.
   *
   * @param gen generation of the new connection
   */
  private void subscribeKnown(int gen) {
    List<String> channels = knownChannels;
    WebSocket current = socket;
    if (channels == null || current == null || gen != generation.get()) {
      return;
    }
    synchronized (subscriptionLock) {
      plan = null;
      planGeneration = gen;
    }
    log.info("Subscribing to Delta channels {} for {}", channels, symbols);
    dataExpected = true;
    lastDataAt = clock.instant();
    current
        .sendText(codec.subscribe(channels, symbols), true)
        .whenComplete((ws, error) -> {
          if (error != null) {
            onDisconnected(gen, "subscribe failed: " + rootMessage(error));
          }
        });
  }

  /**
   * Replaces the connection at once, without counting it as a failure. Used after the probe: Delta
   * may drop a socket's other subscriptions when it refuses one, so the probed socket is not
   * trusted for prices; a clean socket subscribes only accepted names.
   *
   * @param gen generation of the connection to replace
   * @param reason cause for the log
   */
  private synchronized void restart(int gen, String reason) {
    if (gen != generation.get() || state == StreamState.STOPPED) {
      return;
    }
    generation.incrementAndGet();
    dataExpected = false;
    WebSocket old = socket;
    socket = null;
    if (old != null) {
      old.sendClose(WebSocket.NORMAL_CLOSURE, "resubscribing").whenComplete((ws, e) -> old.abort());
    }
    log.info("Replacing Delta connection: {}", reason);
    changeState(StreamState.RECONNECTING);
    scheduler.execute(this::connect);
  }

  /**
   * Starts a fresh subscription plan for a new connection: the full ticker first (prices need it),
   * then the fast feeds. Feeds whose name list is configured empty are skipped.
   *
   * @param gen generation of the new connection
   */
  private void startSubscriptions(int gen) {
    List<ChannelSubscriptionPlan.Feed> feeds = new ArrayList<>();
    feeds.add(new ChannelSubscriptionPlan.Feed("full ticker", properties.tickerChannels(), true));
    List<String> topOfBook = topOfBookChannels();
    if (!topOfBook.isEmpty()) {
      feeds.add(new ChannelSubscriptionPlan.Feed("best bid/ask", topOfBook, false));
    }
    if (!properties.tradeChannels().isEmpty()) {
      feeds.add(new ChannelSubscriptionPlan.Feed("trades", properties.tradeChannels(), false));
    }
    synchronized (subscriptionLock) {
      plan = new ChannelSubscriptionPlan(feeds);
      planGeneration = gen;
    }
    subscribeNext(gen);
  }

  /**
   * Sends the plan's next subscribe request, one channel per message, and arms its timeout.
   *
   * @param gen generation of the connection the plan belongs to
   */
  private void subscribeNext(int gen) {
    String channel;
    int sequence;
    synchronized (subscriptionLock) {
      if (plan == null || planGeneration != gen || gen != generation.get()) {
        return;
      }
      var next = plan.next();
      if (next.isEmpty()) {
        return;
      }
      channel = next.get();
      sequence = ++subscribeSequence;
      subscriptionErrorSeen = false;
    }
    WebSocket current = socket;
    if (current == null) {
      return;
    }
    log.debug("Subscribing to Delta channel {} for {}", channel, symbols);
    current
        .sendText(codec.subscribe(channel, symbols), true)
        .whenComplete((ws, error) -> {
          if (error != null) {
            onDisconnected(gen, "subscribe failed: " + rootMessage(error));
          }
        });
    scheduler.schedule(
        () -> onSubscribeTimeout(gen, sequence),
        properties.subscribeTimeout().toMillis(),
        TimeUnit.MILLISECONDS);
  }

  /** Matches Delta's answer to the channel awaiting one. */
  private void onSubscribed(DeltaWsMessage.Subscribed answer) {
    int gen;
    Boolean accepted = null;
    synchronized (subscriptionLock) {
      gen = planGeneration;
      if (plan == null) {
        onKnownChannelsAnswer(gen, answer);
        return;
      }
      String pending = plan.awaitingChannel();
      if (pending != null && answer.refused().contains(pending)) {
        accepted = false;
      } else if (pending != null && answer.accepted().contains(pending)) {
        accepted = true;
      }
    }
    if (accepted == null) {
      log.debug("Delta subscription answer for no pending channel: {}", answer);
      return;
    }
    resolvePending(gen, accepted, accepted ? "accepted" : "refused by Delta");
  }

  /**
   * Handles the answer to the one-message subscription of known names: the ticker being listed
   * means prices are coming; a refusal means the names changed, so they are probed again.
   */
  private void onKnownChannelsAnswer(int gen, DeltaWsMessage.Subscribed answer) {
    if (!answer.refused().isEmpty()) {
      log.warn("Delta refused known channels {}; probing channel names again", answer.refused());
      knownChannels = null;
      scheduler.execute(() -> restart(gen, "channel names changed"));
      return;
    }
    log.info("Delta subscription confirmed: {}", answer.accepted());
    if (answer.accepted().stream().anyMatch(properties.tickerChannels()::contains)) {
      markConnected();
    }
  }

  /**
   * Logs a server error. Delta may answer an unknown channel only with a generic "Subscription
   * forbidden" error that names no channel; it is remembered and decides the pending channel when
   * its timeout fires, so a late error can never be blamed on the next channel.
   */
  private void onServerError(DeltaWsMessage.ServerError error) {
    String detail = error.detail();
    boolean aboutSubscription =
        detail != null && detail.toLowerCase(Locale.ROOT).contains("subscri");
    synchronized (subscriptionLock) {
      String pending = plan == null ? null : plan.awaitingChannel();
      if (aboutSubscription && pending != null) {
        subscriptionErrorSeen = true;
        log.debug("Delta subscription error while waiting for {}: {}", pending, detail);
        return;
      }
      if (aboutSubscription && plan == null && knownChannels != null) {
        int gen = planGeneration;
        log.warn("Delta refused the known channels ({}); probing channel names again", detail);
        knownChannels = null;
        scheduler.execute(() -> restart(gen, "channel names changed"));
        return;
      }
    }
    log.warn("Delta WebSocket error: {}", detail);
  }

  /**
   * Decides a channel Delta did not answer in time: refused if a subscription error arrived
   * meanwhile, otherwise accepted (a quiet channel, such as trades on testnet, may send nothing).
   */
  private void onSubscribeTimeout(int gen, int sequence) {
    boolean refused;
    synchronized (subscriptionLock) {
      if (plan == null
          || planGeneration != gen
          || sequence != subscribeSequence
          || plan.awaitingChannel() == null) {
        return;
      }
      refused = subscriptionErrorSeen;
    }
    resolvePending(
        gen,
        !refused,
        refused ? "refused (subscription error, no answer)" : "assumed accepted (no answer)");
  }

  /**
   * Applies the outcome of the pending channel, reports when the plan is complete and sends the
   * next request.
   */
  private void resolvePending(int gen, boolean accepted, String how) {
    String channel;
    boolean requiredAccepted = false;
    List<ChannelSubscriptionPlan.Result> finished = null;
    synchronized (subscriptionLock) {
      if (plan == null || planGeneration != gen || plan.awaitingChannel() == null) {
        return;
      }
      channel = plan.awaitingChannel();
      int before = plan.results().size();
      if (accepted) {
        plan.accepted();
      } else {
        plan.refused();
      }
      List<ChannelSubscriptionPlan.Result> results = plan.results();
      if (results.size() > before) {
        var latest = results.getLast();
        requiredAccepted = latest.subscribed() && latest.feed().required();
      }
      if (plan.isDone()) {
        finished = results;
      }
    }
    if (accepted) {
      log.info("Delta channel {} {} for {}", channel, how, symbols);
    } else {
      log.warn("Delta channel {} {}; trying the next name if any", channel, how);
    }
    if (requiredAccepted) {
      markConnected();
    }
    if (finished != null) {
      reportSubscriptions(finished);
      List<String> learned =
          finished.stream()
              .filter(ChannelSubscriptionPlan.Result::subscribed)
              .map(ChannelSubscriptionPlan.Result::channel)
              .toList();
      boolean tickerOk = finished.stream().anyMatch(r -> r.feed().required() && r.subscribed());
      if (tickerOk) {
        knownChannels = learned;
        restart(gen, "channel names learned " + learned + "; resubscribing on a clean connection");
        return;
      }
    }
    subscribeNext(gen);
  }

  /** Summarises which feeds are live, so a degraded feed is visible in the log. */
  private void reportSubscriptions(List<ChannelSubscriptionPlan.Result> results) {
    for (var result : results) {
      if (result.subscribed()) {
        continue;
      }
      if (result.feed().required()) {
        log.error(
            "Delta refused every {} channel {}: no live prices. Set"
                + " tradepilot.exchange.delta.websocket.ticker-channels to a name this host accepts",
            result.feed().purpose(),
            result.feed().candidates());
      } else {
        log.warn(
            "Delta refused every {} channel {}; prices still update with the full ticker (about"
                + " every 5 s)",
            result.feed().purpose(),
            result.feed().candidates());
      }
    }
    log.info(
        "Delta live feeds: {}",
        results.stream()
            .map(r -> r.feed().purpose() + "=" + (r.subscribed() ? r.channel() : "unavailable"))
            .toList());
  }

  /**
   * Logs the raw text of the first message of each data kind once per run, so the real payload
   * shape of every channel can be checked in the log without debug logging.
   */
  private void logFirstSample(DeltaWsMessage message, String text) {
    boolean data =
        message instanceof DeltaWsMessage.TickerUpdate
            || message instanceof DeltaWsMessage.TopOfBook
            || message instanceof DeltaWsMessage.MarkPrice
            || message instanceof DeltaWsMessage.Trade;
    if (data && loggedSamples.add(message.getClass())) {
      String sample = text.length() > 600 ? text.substring(0, 600) + "..." : text;
      log.info("First Delta {} message: {}", message.getClass().getSimpleName(), sample);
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
    private final QuoteWindow window;
    private final StringBuilder buffer = new StringBuilder();

    /**
     * @param gen connection generation this handler belongs to
     * @param window where this connection's quotes are kept
     */
    Handler(int gen, QuoteWindow window) {
      this.gen = gen;
      this.window = window;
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
      lastDataAt = clock.instant();
      dataExpected = false;
      log.info("Delta WebSocket connected to {}", url());
      webSocket
          .sendText(codec.enableHeartbeat(), true)
          .whenComplete((ws, error) -> {
            if (error != null) {
              onDisconnected(gen, "enable heartbeat failed: " + rootMessage(error));
            } else if (knownChannels != null) {
              subscribeKnown(gen);
            } else {
              startSubscriptions(gen);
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
          handle(message, window);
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
