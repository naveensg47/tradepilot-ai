package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the Delta live price WebSocket, bound from {@code
 * tradepilot.exchange.delta.websocket.*}.
 *
 * @param url WebSocket endpoint; defaults to the India testnet socket
 * @param connectTimeout TCP and handshake timeout for one connection attempt
 * @param heartbeatTimeout reconnect when no message (tick or heartbeat) arrived for this long;
 *     Delta sends a heartbeat every 30 seconds once enabled
 * @param initialBackoff delay before the first reconnect attempt; doubles on each failure
 * @param maxBackoff upper bound of the reconnect delay
 */
@ConfigurationProperties("tradepilot.exchange.delta.websocket")
public record DeltaWebSocketProperties(
    @DefaultValue("wss://socket-ind.testnet.deltaex.org") URI url,
    @DefaultValue("10s") Duration connectTimeout,
    @DefaultValue("35s") Duration heartbeatTimeout,
    @DefaultValue("1s") Duration initialBackoff,
    @DefaultValue("30s") Duration maxBackoff) {

  /** Validates the durations at startup so misconfiguration fails fast. */
  public DeltaWebSocketProperties {
    if (heartbeatTimeout.isNegative() || heartbeatTimeout.isZero()) {
      throw new IllegalArgumentException("heartbeatTimeout must be positive");
    }
    if (initialBackoff.isNegative() || maxBackoff.compareTo(initialBackoff) < 0) {
      throw new IllegalArgumentException("need 0 <= initialBackoff <= maxBackoff");
    }
  }
}
