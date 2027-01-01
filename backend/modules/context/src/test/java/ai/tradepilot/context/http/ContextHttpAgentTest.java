package ai.tradepilot.context.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests that {@link ContextHttp#getAs} names the client once, against a local server. */
class ContextHttpAgentTest {

  @Test
  void sendsOnlyTheGivenName() throws Exception {
    List<String> agents = new ArrayList<>();
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        call -> {
          agents.addAll(call.getRequestHeaders().get("User-Agent"));
          call.sendResponseHeaders(200, 2);
          call.getResponseBody().write("ok".getBytes());
          call.close();
        });
    server.start();
    try {
      String url = "http://localhost:" + server.getAddress().getPort() + "/";
      assertThat(new ContextHttp().getAs(url, "Mozilla/5.0")).asString().isEqualTo("ok");
    } finally {
      server.stop(0);
    }
    assertThat(agents).containsExactly("Mozilla/5.0");
  }
}
