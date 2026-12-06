package ai.tradepilot.common.exchange;

import ai.tradepilot.common.domain.Ticker;

/**
 * Callback that receives pushed market data from a {@link MarketDataStream} (observer pattern).
 *
 * <p>Calls arrive on the adapter's own threads (network I/O or its reconnect scheduler), so
 * implementations must be thread-safe, return quickly and not throw. Slow work belongs on another
 * thread.
 */
public interface MarketDataListener {

  /**
   * Called for every ticker update pushed by the exchange.
   *
   * @param ticker latest snapshot of one instrument
   */
  void onTicker(Ticker ticker);

  /**
   * Called whenever the connection state changes. A transition to {@link StreamState#CONNECTED}
   * after {@link StreamState#RECONNECTING} means updates may have been missed while disconnected.
   *
   * @param state the new state
   */
  default void onStateChanged(StreamState state) {}
}
