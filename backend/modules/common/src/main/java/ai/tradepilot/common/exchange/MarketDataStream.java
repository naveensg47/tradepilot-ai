package ai.tradepilot.common.exchange;

import java.util.Map;
import java.util.Set;

/**
 * Port for live, pushed market data (the streaming counterpart of {@link ExchangeGateway}).
 *
 * <p>Adapters own the connection: they connect, subscribe, detect silent drops and reconnect with
 * backoff on their own. Callers only start, stop and listen. A Zerodha adapter can implement the
 * same interface later.
 */
public interface MarketDataStream {

  /** Returns a short identifier of the venue, for example {@code delta-india}. */
  String exchangeId();

  /**
   * Connects and subscribes to ticker updates. Returns immediately; connecting happens in the
   * background and is retried until {@link #stop()} is called.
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

  /**
   * The newest best bid and ask per symbol, as already received from the account in use. For
   * reports only: it never fetches anything, and no trading rule may read it (ADR-0187).
   */
  default Map<String, ObservedQuote> observedQuotes() {
    return Map.of();
  }
}
