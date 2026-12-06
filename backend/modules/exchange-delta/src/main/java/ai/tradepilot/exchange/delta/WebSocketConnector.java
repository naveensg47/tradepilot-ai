package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Opens one WebSocket connection. A seam between the stream's reconnect logic and the network, so
 * tests can hand the stream a fake socket instead of a real server.
 */
@FunctionalInterface
interface WebSocketConnector {

  /**
   * Starts an asynchronous connection.
   *
   * @param uri endpoint
   * @param listener receives the socket's events
   * @return completes with the open socket, or exceptionally if the handshake fails
   */
  CompletableFuture<WebSocket> connect(URI uri, WebSocket.Listener listener);

  /**
   * Production connector built on the JDK's {@link HttpClient} WebSocket support (no extra
   * dependency).
   *
   * @param connectTimeout handshake timeout
   * @param userAgent User-Agent header; Delta's CDN rejects requests without one
   * @return the connector
   */
  static WebSocketConnector jdk(Duration connectTimeout, String userAgent) {
    HttpClient client = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    return (uri, listener) ->
        client
            .newWebSocketBuilder()
            .connectTimeout(connectTimeout)
            .header("User-Agent", userAgent)
            .buildAsync(uri, listener);
  }
}
