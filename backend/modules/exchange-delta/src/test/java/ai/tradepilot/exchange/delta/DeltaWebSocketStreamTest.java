package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.MarketDataListener;
import ai.tradepilot.common.exchange.StreamState;
import java.net.URI;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tests the reconnect and heartbeat logic of {@link DeltaWebSocketStream} against fake sockets, so
 * no network is needed. Delays are milliseconds; Awaitility waits for the asynchronous effects.
 */
class DeltaWebSocketStreamTest {

  private static final String TICK =
      "{\"type\":\"v2/ticker\",\"symbol\":\"BTCUSD\",\"close\":\"67000\",\"mark_price\":\"67001\"}";

  private final FakeConnector connector = new FakeConnector();
  private final RecordingListener listener = new RecordingListener();
  private DeltaWebSocketStream stream;

  @AfterEach
  void tearDown() {
    if (stream != null) {
      stream.stop();
    }
  }

  @Test
  void subscribesOnOpenAndDeliversTicks() {
    start(Duration.ofSeconds(30));
    FakeSocket socket = connector.awaitConnection(1);

    assertThat(socket.sent)
        .containsExactly("{\"type\":\"enable_heartbeat\"}", subscribe("v2/ticker"));

    socket.receive(TICK);

    assertThat(listener.tickers).singleElement().extracting(Ticker::symbol).isEqualTo("BTCUSD");
    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
    assertThat(listener.states).containsExactly(StreamState.CONNECTING, StreamState.CONNECTED);
  }

  @Test
  void subscribesOneChannelAtATimeAndTriesTheNextNameWhenRefused() {
    start(Duration.ofSeconds(30));
    FakeSocket socket = connector.awaitConnection(1);

    socket.receive(ack("v2/ticker"));
    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
    assertThat(socket.sent).last().isEqualTo(subscribe("l1_orderbook"));

    socket.receive(refusal("l1_orderbook"));
    assertThat(socket.sent).last().isEqualTo(subscribe("ob_l1"));

    socket.receive(ack("v2/ticker", "ob_l1"));
    assertThat(socket.sent).last().isEqualTo(subscribe("all_trades"));

    socket.receive(ack("v2/ticker", "ob_l1", "all_trades"));
    assertThat(socket.sent).hasSize(5);
  }

  @Test
  void aGenericSubscriptionErrorRefusesThePendingChannelAfterItsTimeout() {
    // The timeout must outlast the test thread sending the ticker ack and the error; at 100 ms a
    // busy CI machine could time out v2/ticker first and move the plan past the channel under test.
    start(Duration.ofSeconds(30), Duration.ofSeconds(1));
    FakeSocket socket = connector.awaitConnection(1);
    socket.receive(ack("v2/ticker"));

    // Delta's answer to an unknown channel, naming no channel (seen on the India testnet).
    socket.receive(
        "{\"message\":\"Subscription forbidden: Invalid channel array\",\"type\":\"error\"}");

    await().atMost(Duration.ofSeconds(5)).until(() -> socket.sent.contains(subscribe("ob_l1")));
    assertThat(socket.sent).doesNotContain(subscribe("all_trades"));
  }

  @Test
  void aChannelWithNoAnswerIsAssumedAccepted() {
    start(Duration.ofSeconds(30), Duration.ofMillis(100));
    FakeSocket probe = connector.awaitConnection(1);

    FakeSocket clean = connector.awaitConnection(2);
    assertThat(probe.sent).doesNotContain(subscribe("ob_l1"), subscribe("trades"));
    // The clean socket sends enable_heartbeat before subscribing, from the stream's own thread, so
    // wait for the subscribe rather than reading the list the instant the socket connects.
    String expected = subscribe("v2/ticker", "l1_orderbook", "all_trades");
    await().atMost(Duration.ofSeconds(5)).until(() -> clean.sent.contains(expected));
    assertThat(clean.sent).last().isEqualTo(expected);
  }

  @Test
  void afterProbingReconnectsAndSubscribesOnlyAcceptedNamesInOneMessage() {
    start(Duration.ofSeconds(30));
    FakeSocket probe = connector.awaitConnection(1);
    probe.receive(ack("v2/ticker"));
    probe.receive(refusal("l1_orderbook"));
    probe.receive(refusal("ob_l1"));
    probe.receive(ack("v2/ticker", "all_trades"));

    // Delta may drop a socket's subscriptions when it refuses one, so prices come from a new one.
    FakeSocket clean = connector.awaitConnection(2);
    assertThat(probe.aborted).isTrue();
    assertThat(clean.sent)
        .containsExactly("{\"type\":\"enable_heartbeat\"}", subscribe("v2/ticker", "all_trades"));

    clean.receive(ack("v2/ticker", "all_trades"));
    clean.receive(TICK);
    assertThat(listener.tickers).hasSize(1);
    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
  }

  @Test
  void pricesKeepFlowingWhenEveryFastChannelIsRefused() {
    start(Duration.ofSeconds(30));
    FakeSocket probe = connector.awaitConnection(1);
    probe.receive(ack("v2/ticker"));
    probe.receive(refusal("l1_orderbook"));
    probe.receive(refusal("ob_l1"));
    probe.receive(refusal("all_trades"));
    probe.receive(refusal("trades"));

    FakeSocket clean = connector.awaitConnection(2);
    assertThat(clean.sent).last().isEqualTo(subscribe("v2/ticker"));
    clean.receive(TICK);

    assertThat(listener.tickers).hasSize(1);
    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
  }

  @Test
  void reconnectsWhenHeartbeatsArriveButPricesStop() {
    start(Duration.ofSeconds(30), Duration.ofSeconds(30), Duration.ofMillis(300));
    FakeSocket probe = connector.awaitConnection(1);
    probe.receive(ack("v2/ticker"));
    probe.receive(refusal("l1_orderbook"));
    probe.receive(refusal("ob_l1"));
    probe.receive(refusal("all_trades"));
    probe.receive(refusal("trades"));
    FakeSocket clean = connector.awaitConnection(2);
    clean.receive(TICK);

    // Only heartbeats from now on: the socket is alive but the subscription is gone.
    for (int i = 0; i < 10 && connector.connections.size() < 3; i++) {
      clean.receive("{\"type\":\"heartbeat\"}");
      sleep(100);
    }

    FakeSocket third = connector.awaitConnection(3);
    assertThat(clean.aborted).isTrue();
    assertThat(third.sent).last().isEqualTo(subscribe("v2/ticker"));
  }

  @Test
  void probesAgainWhenKnownNamesAreRefused() {
    start(Duration.ofSeconds(30));
    FakeSocket probe = connector.awaitConnection(1);
    probe.receive(ack("v2/ticker"));
    probe.receive(refusal("l1_orderbook"));
    probe.receive(refusal("ob_l1"));
    probe.receive(ack("v2/ticker", "all_trades"));
    FakeSocket clean = connector.awaitConnection(2);

    clean.receive(
        "{\"message\":\"Subscription forbidden: Invalid channel array\",\"type\":\"error\"}");

    FakeSocket again = connector.awaitConnection(3);
    assertThat(again.sent).last().isEqualTo(subscribe("v2/ticker"));
  }

  @Test
  void deliversFastQuoteAndTradeUpdatesMergedOntoTheTicker() {
    start(Duration.ofSeconds(30));
    FakeSocket socket = connector.awaitConnection(1);
    socket.receive(TICK);

    socket.receive(
        "{\"type\":\"l1_orderbook\",\"symbol\":\"BTCUSD\",\"best_bid\":\"67010\",\"best_ask\":\"67011\"}");
    socket.receive("{\"type\":\"all_trades\",\"symbol\":\"BTCUSD\",\"price\":\"67011\"}");

    assertThat(listener.tickers).hasSize(3);
    Ticker latest = listener.tickers.getLast();
    assertThat(latest.lastPrice()).isEqualByComparingTo("67011");
    assertThat(latest.bestBid()).isEqualByComparingTo("67010");
    assertThat(latest.markPrice()).isEqualByComparingTo("67001");
  }

  @Test
  void holdsFastUpdatesUntilTheFirstFullTicker() {
    start(Duration.ofSeconds(30));
    FakeSocket socket = connector.awaitConnection(1);

    socket.receive("{\"type\":\"all_trades\",\"symbol\":\"BTCUSD\",\"price\":\"67011\"}");

    assertThat(listener.tickers).isEmpty();
    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
  }

  @Test
  void joinsFragmentedMessages() {
    start(Duration.ofSeconds(30));
    FakeSocket socket = connector.awaitConnection(1);

    socket.listener.onText(socket, TICK.substring(0, 20), false);
    socket.listener.onText(socket, TICK.substring(20), true);

    assertThat(listener.tickers).hasSize(1);
  }

  @Test
  void reconnectsAndResubscribesAfterServerClose() {
    start(Duration.ofSeconds(30));
    FakeSocket first = connector.awaitConnection(1);
    first.receive(TICK);

    first.listener.onClose(first, 1006, "gone");

    FakeSocket second = connector.awaitConnection(2);
    assertThat(second.sent)
        .containsExactly("{\"type\":\"enable_heartbeat\"}", subscribe("v2/ticker"));
    second.receive(TICK);
    assertThat(listener.states)
        .containsExactly(
            StreamState.CONNECTING,
            StreamState.CONNECTED,
            StreamState.RECONNECTING,
            StreamState.CONNECTED);
    assertThat(first.aborted).isTrue();
  }

  @Test
  void retriesWhenTheHandshakeFails() {
    connector.failNext = true;
    start(Duration.ofSeconds(30));

    FakeSocket socket = connector.awaitConnection(2);
    socket.receive(TICK);

    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
  }

  @Test
  void replacesASilentConnection() {
    start(Duration.ofMillis(200));
    FakeSocket first = connector.awaitConnection(1);
    first.receive(TICK);

    // No heartbeat or tick follows, so the watchdog must replace the connection.
    connector.awaitConnection(2);
    assertThat(first.aborted).isTrue();
  }

  @Test
  void ignoresEventsFromAReplacedConnection() {
    start(Duration.ofSeconds(30));
    FakeSocket first = connector.awaitConnection(1);
    first.listener.onClose(first, 1006, "gone");
    FakeSocket second = connector.awaitConnection(2);
    second.receive(TICK);

    first.listener.onError(first, new IllegalStateException("late error"));
    first.receive(TICK);

    assertThat(stream.state()).isEqualTo(StreamState.CONNECTED);
    assertThat(listener.tickers).hasSize(1);
    assertThat(connector.connections).hasSize(2);
  }

  @Test
  void stopClosesAndDoesNotReconnect() throws InterruptedException {
    start(Duration.ofSeconds(30));
    FakeSocket socket = connector.awaitConnection(1);

    stream.stop();
    socket.listener.onClose(socket, 1000, "bye");
    Thread.sleep(100);

    assertThat(stream.state()).isEqualTo(StreamState.STOPPED);
    assertThat(socket.closeSent).isTrue();
    assertThat(connector.connections).hasSize(1);
  }

  /** Starts the stream with a long subscribe timeout, so only explicit answers move the plan. */
  private void start(Duration heartbeatTimeout) {
    start(heartbeatTimeout, Duration.ofSeconds(30));
  }

  /** Builds the subscribe message the stream sends for the given channels. */
  private static String subscribe(String... channels) {
    StringBuilder json = new StringBuilder("{\"type\":\"subscribe\",\"payload\":{\"channels\":[");
    for (int i = 0; i < channels.length; i++) {
      json.append(i == 0 ? "" : ",")
          .append("{\"name\":\"")
          .append(channels[i])
          .append("\",\"symbols\":[\"BTCUSD\"]}");
    }
    return json.append("]}}").toString();
  }

  /** Sleeps without a checked exception. */
  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** Builds Delta's acknowledgement listing the given channels as subscribed. */
  private static String ack(String... channels) {
    StringBuilder json = new StringBuilder("{\"type\":\"subscriptions\",\"channels\":[");
    for (int i = 0; i < channels.length; i++) {
      json.append(i == 0 ? "" : ",").append("{\"name\":\"").append(channels[i]).append("\"}");
    }
    return json.append("]}").toString();
  }

  /** Builds Delta's acknowledgement refusing one channel. */
  private static String refusal(String channel) {
    return "{\"type\":\"subscriptions\",\"channels\":[{\"name\":\""
        + channel
        + "\",\"error\":\"subscription forbidden on this invalid channel\"}]}";
  }

  private void start(Duration heartbeatTimeout, Duration subscribeTimeout) {
    start(heartbeatTimeout, subscribeTimeout, Duration.ofSeconds(30));
  }

  private void start(Duration heartbeatTimeout, Duration subscribeTimeout, Duration dataTimeout) {
    DeltaWebSocketProperties properties =
        new DeltaWebSocketProperties(
            URI.create("wss://example.test"),
            Duration.ofSeconds(1),
            heartbeatTimeout,
            Duration.ofMillis(10),
            Duration.ofMillis(50),
            List.of("v2/ticker", "ticker"),
            List.of("l1_orderbook", "ob_l1"),
            List.of("all_trades", "trades"),
            subscribeTimeout,
            dataTimeout);
    stream =
        new DeltaWebSocketStream(
            connector,
            properties,
            new DeltaWsCodec(JsonMapper.builder().build()),
            new ReconnectBackoff(
                properties.initialBackoff(), properties.maxBackoff(), RandomGenerator.getDefault()),
            Clock.systemUTC());
    stream.start(Set.of("BTCUSD"), listener);
  }

  /** Records what the stream reports. */
  private static final class RecordingListener implements MarketDataListener {
    final List<Ticker> tickers = new CopyOnWriteArrayList<>();
    final List<StreamState> states = new CopyOnWriteArrayList<>();

    @Override
    public void onTicker(Ticker ticker) {
      tickers.add(ticker);
    }

    @Override
    public void onStateChanged(StreamState state) {
      states.add(state);
    }
  }

  /** Hands out fake sockets and opens them immediately, or fails one handshake on request. */
  private static final class FakeConnector implements WebSocketConnector {
    final List<FakeSocket> connections = new CopyOnWriteArrayList<>();
    volatile boolean failNext;

    @Override
    public CompletableFuture<WebSocket> connect(URI uri, WebSocket.Listener listener) {
      if (failNext) {
        failNext = false;
        connections.add(new FakeSocket(listener));
        return CompletableFuture.failedFuture(new java.io.IOException("handshake refused"));
      }
      FakeSocket socket = new FakeSocket(listener);
      connections.add(socket);
      listener.onOpen(socket);
      return CompletableFuture.completedFuture(socket);
    }

    /** Waits until the n-th connection exists and returns it. */
    FakeSocket awaitConnection(int n) {
      await().atMost(Duration.ofSeconds(3)).until(() -> connections.size() >= n);
      return connections.get(n - 1);
    }
  }

  /** Minimal in-memory {@link WebSocket} that records outbound traffic. */
  private static final class FakeSocket implements WebSocket {
    final WebSocket.Listener listener;
    final List<String> sent = new CopyOnWriteArrayList<>();
    volatile boolean closeSent;
    volatile boolean aborted;

    FakeSocket(WebSocket.Listener listener) {
      this.listener = listener;
    }

    /** Simulates one complete inbound text message. */
    void receive(String text) {
      listener.onText(this, text, true);
    }

    @Override
    public CompletableFuture<WebSocket> sendText(CharSequence data, boolean last) {
      sent.add(data.toString());
      return CompletableFuture.completedFuture(this);
    }

    @Override
    public CompletableFuture<WebSocket> sendBinary(ByteBuffer data, boolean last) {
      return CompletableFuture.completedFuture(this);
    }

    @Override
    public CompletableFuture<WebSocket> sendPing(ByteBuffer message) {
      return CompletableFuture.completedFuture(this);
    }

    @Override
    public CompletableFuture<WebSocket> sendPong(ByteBuffer message) {
      return CompletableFuture.completedFuture(this);
    }

    @Override
    public CompletableFuture<WebSocket> sendClose(int statusCode, String reason) {
      closeSent = true;
      return CompletableFuture.completedFuture(this);
    }

    @Override
    public void request(long n) {}

    @Override
    public String getSubprotocol() {
      return "";
    }

    @Override
    public boolean isOutputClosed() {
      return closeSent;
    }

    @Override
    public boolean isInputClosed() {
      return aborted;
    }

    @Override
    public void abort() {
      aborted = true;
    }
  }
}
