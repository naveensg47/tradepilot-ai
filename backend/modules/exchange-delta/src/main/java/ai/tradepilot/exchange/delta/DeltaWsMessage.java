package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Ticker;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Typed view of one inbound Delta WebSocket message. A sealed interface lets the stream handle
 * every kind with an exhaustive {@code switch}, so a new kind cannot be forgotten silently.
 */
sealed interface DeltaWsMessage {

  /**
   * A {@code v2/ticker} update.
   *
   * @param ticker the mapped ticker
   */
  record TickerUpdate(Ticker ticker) implements DeltaWsMessage {}

  /**
   * An {@code l1_orderbook} update: the best bid and ask, pushed as soon as either changes (Delta
   * publishes at most every 100 ms, and at least every 5 s when nothing changes).
   *
   * @param symbol instrument symbol
   * @param bestBid best bid price, {@code null} if the bid side is empty
   * @param bestAsk best ask price, {@code null} if the ask side is empty
   * @param timestamp exchange time of the book state, {@code null} if Delta omitted it
   */
  record TopOfBook(String symbol, BigDecimal bestBid, BigDecimal bestAsk, Instant timestamp)
      implements DeltaWsMessage {}

  /**
   * A {@code mark_price} update: the mark price together with the best bid and ask. On hosts that
   * refuse the order book channels (the India testnet) this is the fastest source of quotes, about
   * one update per second.
   *
   * @param symbol instrument symbol, without Delta's {@code MARK:} prefix
   * @param markPrice mark price
   * @param bestBid best bid, {@code null} if absent
   * @param bestAsk best ask, {@code null} if absent
   * @param timestamp exchange time, {@code null} if Delta omitted it
   */
  record MarkPrice(
      String symbol,
      BigDecimal markPrice,
      BigDecimal bestBid,
      BigDecimal bestAsk,
      Instant timestamp)
      implements DeltaWsMessage {}

  /**
   * One {@code all_trades} execution: pushed the moment it happens, so it is the fastest source of
   * the last traded price.
   *
   * @param symbol instrument symbol
   * @param price execution price
   * @param timestamp exchange time of the execution, {@code null} if Delta omitted it
   */
  record Trade(String symbol, BigDecimal price, Instant timestamp) implements DeltaWsMessage {}

  /** A server heartbeat; proves the connection is alive while no ticks arrive. */
  record Heartbeat() implements DeltaWsMessage {}

  /**
   * Answer to a subscribe request.
   *
   * @param accepted channel names the server confirmed
   * @param refused channel names the server refused (unknown or forbidden on this host)
   */
  record Subscribed(List<String> accepted, List<String> refused) implements DeltaWsMessage {}

  /**
   * An error reported by the server, for example an unknown symbol.
   *
   * @param detail the server's message, or the raw error JSON when it has none
   */
  record ServerError(String detail) implements DeltaWsMessage {}

  /**
   * Any other message, kept only for debug logging.
   *
   * @param type the message's {@code type} field, or {@code unknown}
   */
  record Ignored(String type) implements DeltaWsMessage {}
}
