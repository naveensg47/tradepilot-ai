package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Diagnostic, not a regression test: asks the real Delta socket which market data channel names it
 * accepts, so the best bid/ask feed can be wired to a name that works on this host (ADR-0021).
 *
 * <p>Each candidate gets its own fresh connection, because Delta appears to drop a socket's other
 * subscriptions when it refuses one. For every name it prints whether Delta accepted it, the error
 * text if not, how many data messages arrived in {@code PROBE_SECONDS} (default 8) and the first
 * one, shortened. Run it with {@code ./gradlew :modules:exchange-delta:testnetSmoke --tests
 * '*ChannelProbe*'} and paste the report. Override the endpoint with {@code DELTA_WS_URL}.
 */
@Tag("testnet")
class DeltaChannelProbeTest {

  /** Names Delta has used for order book, quote, price and trade data across hosts and versions. */
  private static final List<String> CANDIDATES =
      List.of(
          "l1_orderbook",
          "ob_l1",
          "l2_orderbook",
          "ob_l2",
          "l2_updates",
          "ob_updates",
          "v2/ticker",
          "ticker",
          "all_trades",
          "trades",
          "mark_price",
          "v2/spot_price");

  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void reportsWhichChannelNamesDeltaAccepts() throws Exception {
    URI url =
        URI.create(
            System.getenv().getOrDefault("DELTA_WS_URL", "wss://socket-ind.testnet.deltaex.org"));
    long seconds = Long.parseLong(System.getenv().getOrDefault("PROBE_SECONDS", "8"));
    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    Map<String, String> report = new TreeMap<>();
    for (String channel : CANDIDATES) {
      report.put(channel, probe(client, url, channel, seconds));
    }
    System.out.printf("%nDelta channel probe: %s (BTCUSD, %d s each)%n", url, seconds);
    report.forEach((channel, line) -> System.out.printf("  %-14s %s%n", channel, line));
  }

  /** Subscribes one channel on a fresh socket and summarises what came back. */
  private String probe(HttpClient client, URI url, String channel, long seconds) {
    List<String> messages = new CopyOnWriteArrayList<>();
    WebSocket socket;
    try {
      socket =
          client
              .newWebSocketBuilder()
              .buildAsync(url, new Collector(messages))
              .get(15, TimeUnit.SECONDS);
      String symbol = "mark_price".equals(channel) ? "MARK:BTCUSD" : "BTCUSD";
      String subscribe =
          "{\"type\":\"subscribe\",\"payload\":{\"channels\":[{\"name\":\""
              + channel
              + "\",\"symbols\":[\""
              + symbol
              + "\"]}]}}";
      socket.sendText(subscribe, true).get(5, TimeUnit.SECONDS);
      Thread.sleep(Duration.ofSeconds(seconds));
      socket.abort();
    } catch (Exception e) {
      return "connect failed: " + e;
    }
    String verdict = "no answer";
    int data = 0;
    String first = null;
    for (String text : messages) {
      JsonNode node = json.readTree(text);
      String type = node.path("type").asString("");
      if ("subscriptions".equals(type)) {
        verdict = text.contains("\"error\"") ? "REFUSED " + shorten(text, 160) : "accepted";
      } else if ("error".equals(type)) {
        verdict = "ERROR " + node.path("message").asString(text);
      } else if (!"heartbeat".equals(type)) {
        data++;
        if (first == null) {
          first = shorten(text, 300);
        }
      }
    }
    return verdict + ", " + data + " data msgs" + (first == null ? "" : ", first: " + first);
  }

  /** Shortens a message for the report. */
  private static String shorten(String text, int max) {
    return text.length() <= max ? text : text.substring(0, max) + "...";
  }

  /** Joins fragments and records each complete text message. */
  private static final class Collector implements WebSocket.Listener {
    private final List<String> messages;
    private final StringBuilder buffer = new StringBuilder();

    Collector(List<String> messages) {
      this.messages = messages;
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
      buffer.append(data);
      if (last) {
        messages.add(buffer.toString());
        buffer.setLength(0);
      }
      webSocket.request(1);
      return null;
    }
  }
}
