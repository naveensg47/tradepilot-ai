package ai.tradepilot.exchange.delta;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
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
 * @param tickerChannels channel names for the full ticker, tried in order until Delta accepts one
 * @param topOfBookChannels channel names for the best bid and ask, tried in order
 * @param tradeChannels channel names for trades, tried in order
 * @param subscribeTimeout how long to wait for Delta to answer one subscribe request
 * @param dataTimeout reconnect when the connection is alive (heartbeats) but no price data arrived
 *     for this long; the full ticker alone arrives every 5 s, so silence means a lost subscription
 */
@ConfigurationProperties("tradepilot.exchange.delta.websocket")
public record DeltaWebSocketProperties(
    @DefaultValue("wss://socket-ind.testnet.deltaex.org") URI url,
    @DefaultValue("10s") Duration connectTimeout,
    @DefaultValue("35s") Duration heartbeatTimeout,
    @DefaultValue("1s") Duration initialBackoff,
    @DefaultValue("30s") Duration maxBackoff,
    @DefaultValue({"v2/ticker", "ticker"}) List<String> tickerChannels,
    @DefaultValue({"ob_l1", "l1_orderbook", "l2_orderbook", "mark_price"})
        List<String> topOfBookChannels,
    @DefaultValue({"trades", "all_trades"}) List<String> tradeChannels,
    @DefaultValue("3s") Duration subscribeTimeout,
    @DefaultValue("30s") Duration dataTimeout) {

  /**
   * Settings with the default channel names and subscribe timeout; used by tests and the smoke
   * test.
   *
   * @param url WebSocket endpoint
   * @param connectTimeout TCP and handshake timeout
   * @param heartbeatTimeout silence that triggers a reconnect
   * @param initialBackoff first reconnect delay
   * @param maxBackoff largest reconnect delay
   */
  public DeltaWebSocketProperties(
      URI url,
      Duration connectTimeout,
      Duration heartbeatTimeout,
      Duration initialBackoff,
      Duration maxBackoff) {
    this(
        url,
        connectTimeout,
        heartbeatTimeout,
        initialBackoff,
        maxBackoff,
        List.of("v2/ticker", "ticker"),
        List.of("ob_l1", "l1_orderbook", "l2_orderbook", "mark_price"),
        List.of("trades", "all_trades"),
        Duration.ofSeconds(3),
        Duration.ofSeconds(30));
  }

  /**
   * Validates the settings at startup so misconfiguration fails fast. Marked as the binding
   * constructor because the record also has a convenience constructor. An empty fast-channel list
   * switches that feed off.
   */
  @ConstructorBinding
  public DeltaWebSocketProperties {
    if (heartbeatTimeout.isNegative() || heartbeatTimeout.isZero()) {
      throw new IllegalArgumentException("heartbeatTimeout must be positive");
    }
    if (initialBackoff.isNegative() || maxBackoff.compareTo(initialBackoff) < 0) {
      throw new IllegalArgumentException("need 0 <= initialBackoff <= maxBackoff");
    }
    if (tickerChannels == null || tickerChannels.isEmpty()) {
      throw new IllegalArgumentException("tickerChannels must name at least one channel");
    }
    topOfBookChannels = topOfBookChannels == null ? List.of() : List.copyOf(topOfBookChannels);
    tradeChannels = tradeChannels == null ? List.of() : List.copyOf(tradeChannels);
    tickerChannels = List.copyOf(tickerChannels);
    if (dataTimeout == null || dataTimeout.isNegative() || dataTimeout.isZero()) {
      throw new IllegalArgumentException("dataTimeout must be positive");
    }
  }
}
