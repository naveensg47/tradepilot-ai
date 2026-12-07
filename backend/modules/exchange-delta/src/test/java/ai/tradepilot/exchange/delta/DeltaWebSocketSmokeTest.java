package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.StreamState;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end check of the live price stream against the real Delta WebSocket, for the v1
 * instruments Bitcoin ({@code BTCUSD}) and gold ({@code XAUTUSD}), and a latency report.
 *
 * <p>It listens for {@code SMOKE_SECONDS} (default 30) and prints, per symbol: updates per second,
 * the longest gap between two updates, and the median and 95th percentile delay from Delta's
 * exchange timestamp to our receipt. Before ADR-0020 the longest gap was about 5 seconds (the
 * {@code v2/ticker} interval); with the fast channels it should be well under a second for BTCUSD
 * whenever the book is active. The delay includes the clock difference between Delta and this
 * machine, so keep the system clock synced.
 *
 * <p>Needs no API key (market data is public) but needs network access to Delta, so it only runs
 * with {@code ./gradlew :modules:exchange-delta:testnetSmoke --tests '*WebSocketSmoke*'}. Override
 * the endpoint with {@code DELTA_WS_URL} (production: {@code wss://socket.india.delta.exchange}).
 */
@Tag("testnet")
class DeltaWebSocketSmokeTest {

  /**
   * One received update.
   *
   * @param ticker merged ticker as delivered to the listener
   * @param receivedAt local time of receipt
   */
  private record Received(Ticker ticker, Instant receivedAt) {}

  @Test
  void receivesLiveTicksForBitcoinAndGoldAndReportsLatency() throws InterruptedException {
    URI url =
        URI.create(
            System.getenv().getOrDefault("DELTA_WS_URL", "wss://socket-ind.testnet.deltaex.org"));
    long seconds = Long.parseLong(System.getenv().getOrDefault("SMOKE_SECONDS", "30"));
    var properties =
        new DeltaWebSocketProperties(
            url,
            Duration.ofSeconds(10),
            Duration.ofSeconds(35),
            Duration.ofSeconds(1),
            Duration.ofSeconds(5));
    Clock clock = Clock.systemUTC();
    var stream =
        new DeltaWebSocketStream(
            WebSocketConnector.jdk(properties.connectTimeout(), "TradePilotAI/0.1"),
            properties,
            new DeltaWsCodec(JsonMapper.builder().build()),
            new ReconnectBackoff(
                properties.initialBackoff(), properties.maxBackoff(), RandomGenerator.getDefault()),
            clock);
    var received = new CopyOnWriteArrayList<Received>();
    try {
      stream.start(
          Set.of("BTCUSD", "XAUTUSD"), t -> received.add(new Received(t, clock.instant())));
      Thread.sleep(Duration.ofSeconds(seconds));
    } finally {
      stream.stop();
    }

    System.out.printf("%nDelta live price report: %s, %d s%n", url, seconds);
    Map<String, List<Received>> bySymbol =
        received.stream()
            .collect(
                Collectors.groupingBy(r -> r.ticker().symbol(), TreeMap::new, Collectors.toList()));
    bySymbol.forEach((symbol, updates) -> report(symbol, updates, seconds));

    assertThat(bySymbol).containsKeys("BTCUSD", "XAUTUSD");
    assertThat(received).allSatisfy(r -> assertThat(r.ticker().markPrice()).isPositive());
    assertThat(stream.state()).isEqualTo(StreamState.STOPPED);
  }

  /** Prints the rate, the longest silence and the delay percentiles of one symbol. */
  private static void report(String symbol, List<Received> updates, long seconds) {
    long longestGapMs = 0;
    for (int i = 1; i < updates.size(); i++) {
      long gap =
          Duration.between(updates.get(i - 1).receivedAt(), updates.get(i).receivedAt()).toMillis();
      longestGapMs = Math.max(longestGapMs, gap);
    }
    List<Long> delays = new ArrayList<>();
    for (Received r : updates) {
      if (r.ticker().timestamp() != null) {
        delays.add(Duration.between(r.ticker().timestamp(), r.receivedAt()).toMillis());
      }
    }
    delays.sort(null);
    Ticker last = updates.getLast().ticker();
    System.out.printf(
        "  %-8s %5d updates (%.1f/s), longest gap %d ms, delay median %s ms, p95 %s ms%n"
            + "           last=%s bid=%s ask=%s mark=%s%n",
        symbol,
        updates.size(),
        updates.size() / (double) seconds,
        longestGapMs,
        percentile(delays, 50),
        percentile(delays, 95),
        last.lastPrice(),
        last.bestBid(),
        last.bestAsk(),
        last.markPrice());
  }

  /** Returns the given percentile of sorted values, or "n/a" when there are none. */
  private static String percentile(List<Long> sorted, int pct) {
    if (sorted.isEmpty()) {
      return "n/a";
    }
    int index = Math.min(sorted.size() - 1, (int) Math.ceil(pct / 100.0 * sorted.size()) - 1);
    return String.valueOf(sorted.get(Math.max(0, index)));
  }
}
