package ai.tradepilot.common.exchange;

import java.util.Set;

/**
 * Port for the real market's live prices while orders go to a test exchange (ADR-0113).
 *
 * <p>The AI plans on real-market candles, but on the testnet the main {@link MarketDataStream}
 * carries the testnet's own prices, which drift away from the real market by up to several points.
 * This second stream keeps the real market's prices flowing so that triggers, stops and targets are
 * judged on the market the plan was made for. A separate port, not a second {@link
 * MarketDataStream} bean, so the main feed's wiring never changes.
 */
public interface RealMarketPriceStream {

  /**
   * Connects and subscribes to the real market's ticker updates. Returns immediately; connecting
   * happens in the background and is retried until {@link #stop()} is called.
   *
   * @param symbols instruments to subscribe to, for example {@code BTCUSD}
   * @param listener receives ticks and state changes
   * @throws IllegalStateException if the stream is already running
   */
  void start(Set<String> symbols, MarketDataListener listener);

  /** Closes the connection and stops reconnecting. Safe to call more than once. */
  void stop();

  /** Returns the current connection state. */
  StreamState state();
}
