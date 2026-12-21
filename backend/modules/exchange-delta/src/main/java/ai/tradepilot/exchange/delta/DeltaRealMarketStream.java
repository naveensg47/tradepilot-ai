package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.MarketDataListener;
import ai.tradepilot.common.exchange.RealMarketPriceStream;
import ai.tradepilot.common.exchange.StreamState;
import java.time.Clock;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delta India's real-market price socket, opened next to the testnet socket (ADR-0113). Public
 * channels only, so no key is needed and no order can ever be sent through it.
 *
 * <p>Reuses {@link DeltaWebSocketStream} (heartbeat watchdog, reconnect with backoff, channel name
 * probing) pinned to the real account's socket and channel names. That inner stream is not a Spring
 * bean, so it never follows an account switch: the caller decides when it runs.
 */
@Component
public class DeltaRealMarketStream implements RealMarketPriceStream {

  private static final Logger log = LoggerFactory.getLogger(DeltaRealMarketStream.class);

  private final DeltaWebSocketStream stream;

  /**
   * @param properties REST adapter settings (for the User-Agent)
   * @param webSocketProperties timeouts and backoff, shared with the testnet socket
   * @param live the real market's socket and channel names
   * @param jsonMapper application JSON mapper
   * @param clock time source for the heartbeat watchdog
   */
  @Autowired
  public DeltaRealMarketStream(
      DeltaProperties properties,
      DeltaWebSocketProperties webSocketProperties,
      DeltaLiveProperties live,
      JsonMapper jsonMapper,
      Clock clock) {
    this(
        new DeltaWebSocketStream(
            WebSocketConnector.jdk(webSocketProperties.connectTimeout(), properties.userAgent()),
            webSocketProperties,
            new DeltaWsCodec(jsonMapper),
            new ReconnectBackoff(
                webSocketProperties.initialBackoff(),
                webSocketProperties.maxBackoff(),
                RandomGenerator.getDefault()),
            clock,
            () -> ExchangeVenue.LIVE,
            live));
    log.info("Delta real-market price socket configured: {}", live.websocketUrl());
  }

  /**
   * Test constructor.
   *
   * @param stream the socket, pinned to the real market
   */
  DeltaRealMarketStream(DeltaWebSocketStream stream) {
    this.stream = stream;
  }

  /** {@inheritDoc} */
  @Override
  public void start(Set<String> symbols, MarketDataListener listener) {
    log.info("Starting Delta real-market prices for {}", symbols);
    stream.start(symbols, listener);
  }

  /** {@inheritDoc} */
  @Override
  public void stop() {
    stream.stop();
  }

  /** {@inheritDoc} */
  @Override
  public StreamState state() {
    return stream.state();
  }
}
