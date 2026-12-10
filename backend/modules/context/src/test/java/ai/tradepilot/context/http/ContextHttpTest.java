package ai.tradepilot.context.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests the feed HTTP client against a local JDK HTTP server. */
class ContextHttpTest {

  private HttpServer server;
  private String base;
  private final ContextHttp http = new ContextHttp(HttpClient.newHttpClient());

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/ok",
        exchange -> {
          byte[] body =
              ("key=" + exchange.getRequestHeaders().getFirst("X-API-Key"))
                  .getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.createContext(
        "/limited",
        exchange -> {
          exchange.sendResponseHeaders(429, -1);
          exchange.close();
        });
    server.start();
    base = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void sendsHeadersAndReturnsTheBody() {
    byte[] body = http.get(base + "/ok", Map.of("X-API-Key", "abc"));

    assertThat(new String(body, StandardCharsets.UTF_8)).isEqualTo("key=abc");
  }

  @Test
  void errorStatusNamesOnlyTheHost() {
    assertThatThrownBy(() -> http.get(base + "/limited?token=secret", Map.of()))
        .isInstanceOf(FeedException.class)
        .hasMessageContaining("429")
        .hasMessageNotContaining("secret");
  }
}
