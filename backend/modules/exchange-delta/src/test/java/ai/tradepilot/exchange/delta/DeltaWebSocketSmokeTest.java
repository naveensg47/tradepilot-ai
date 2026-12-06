package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.StreamState;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end check of the live price stream against the real Delta WebSocket, for the v1
 * instruments Bitcoin ({@code BTCUSD}) and gold ({@code XAUTUSD}). Needs no API key (tickers are
 * public) but needs network access to Delta, so it only runs with {@code ./gradlew
 * :modules:exchange-delta:testnetSmoke}. Override the endpoint with {@code DELTA_WS_URL}.
 */
@Tag("testnet")
class DeltaWebSocketSmokeTest {

  @Test
  void receivesLiveTicksForBitcoinAndGold() {
    URI url =
        URI.create(
            System.getenv().getOrDefault("DELTA_WS_URL", "wss://socket-ind.testnet.deltaex.org"));
    var properties =
        new DeltaWebSocketProperties(
            url,
            Duration.ofSeconds(10),
            Duration.ofSeconds(35),
            Duration.ofSeconds(1),
            Duration.ofSeconds(5));
    var stream =
        new DeltaWebSocketStream(
            WebSocketConnector.jdk(properties.connectTimeout(), "TradePilotAI/0.1"),
            properties,
            new DeltaWsCodec(JsonMapper.builder().build()),
            new ReconnectBackoff(
                properties.initialBackoff(), properties.maxBackoff(), RandomGenerator.getDefault()),
            Clock.systemUTC());
    var ticks = new CopyOnWriteArrayList<Ticker>();
    try {
      stream.start(Set.of("BTCUSD", "XAUTUSD"), ticks::add);
      await()
          .atMost(Duration.ofSeconds(30))
          .until(() -> ticks.stream().map(Ticker::symbol).distinct().count() == 2);
    } finally {
      stream.stop();
    }

    System.out.printf("Received %d ticks from %s%n", ticks.size(), url);
    ticks.stream()
        .collect(java.util.stream.Collectors.toMap(Ticker::symbol, t -> t, (a, b) -> b))
        .values()
        .forEach(t ->
            System.out.printf(
                "  %s last=%s mark=%s bid=%s ask=%s at %s%n",
                t.symbol(), t.lastPrice(), t.markPrice(), t.bestBid(), t.bestAsk(), t.timestamp()));
    assertThat(ticks).extracting(Ticker::symbol).contains("BTCUSD", "XAUTUSD");
    assertThat(ticks).allSatisfy(t -> assertThat(t.markPrice()).isPositive());
    assertThat(stream.state()).isEqualTo(StreamState.STOPPED);
  }
}
