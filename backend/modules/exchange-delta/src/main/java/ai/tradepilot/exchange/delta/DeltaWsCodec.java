package ai.tradepilot.exchange.delta;

import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Encodes outbound and decodes inbound Delta WebSocket messages. Pure functions with no I/O, so
 * every message shape is unit tested without a connection.
 *
 * <p>Protocol summary (docs.delta.exchange, "Websocket Feed"): the client sends {@code
 * {"type":"enable_heartbeat"}} and {@code {"type":"subscribe","payload":{"channels":[...]}}}; the
 * server answers with a {@code subscriptions} acknowledgement, then pushes channel updates and a
 * {@code heartbeat} every 30 seconds.
 *
 * <p>Three kinds of data are combined because no single channel is both complete and fast
 * (ADR-0021): the full ticker (every 5 s), the best bid and ask (on change) and trades (as they
 * happen). Delta knows the same data under different channel names depending on host and API
 * version, so the decoder accepts every known name and {@link ChannelSubscriptionPlan} finds out
 * which one the server takes.
 */
final class DeltaWsCodec {

  /** Message types carrying the full ticker (legacy and current names). */
  static final Set<String> TICKER_TYPES = Set.of("v2/ticker", "ticker");

  /** Message types carrying the best bid and ask. */
  static final Set<String> TOP_OF_BOOK_TYPES = Set.of("l1_orderbook", "ob_l1");

  /** Message types carrying one trade. */
  static final Set<String> TRADE_TYPES = Set.of("all_trades", "trades");

  private final JsonMapper jsonMapper;

  /**
   * @param jsonMapper application JSON mapper
   */
  DeltaWsCodec(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  /** Returns the message that asks Delta to send a heartbeat every 30 seconds. */
  String enableHeartbeat() {
    return jsonMapper.writeValueAsString(Map.of("type", "enable_heartbeat"));
  }

  /**
   * Builds a subscribe request for one channel. One channel per message, because Delta refuses the
   * whole message when any channel in it is unknown.
   *
   * @param channel channel name, for example {@code v2/ticker}
   * @param symbols instrument symbols, for example {@code BTCUSD}
   * @return JSON text to send
   */
  String subscribe(String channel, Collection<String> symbols) {
    ObjectNode message = jsonMapper.createObjectNode().put("type", "subscribe");
    ObjectNode entry = message.putObject("payload").putArray("channels").addObject();
    entry.put("name", channel);
    symbols.forEach(entry.putArray("symbols")::add);
    return message.toString();
  }

  /**
   * Decodes one complete text message. Never throws: malformed input becomes {@link
   * DeltaWsMessage.Ignored} so one bad frame cannot break the connection.
   *
   * @param text complete JSON text of one message
   * @return the typed message
   */
  DeltaWsMessage decode(String text) {
    JsonNode root;
    try {
      root = jsonMapper.readTree(text);
    } catch (JacksonException e) {
      return new DeltaWsMessage.Ignored("malformed");
    }
    String type = root.path("type").asString("unknown");
    if (TICKER_TYPES.contains(type)) {
      return decodeTicker(root);
    }
    if (TOP_OF_BOOK_TYPES.contains(type)) {
      return decodeTopOfBook(root);
    }
    if (TRADE_TYPES.contains(type)) {
      return decodeTrade(root);
    }
    return switch (type) {
      case "heartbeat" -> new DeltaWsMessage.Heartbeat();
      case "subscriptions" -> decodeSubscriptions(root);
      case "error" ->
          new DeltaWsMessage.ServerError(root.path("message").asString(root.toString()));
      default -> new DeltaWsMessage.Ignored(type);
    };
  }

  /** Maps a ticker payload; a ticker without symbol or price is ignored rather than cached. */
  private DeltaWsMessage decodeTicker(JsonNode root) {
    try {
      DeltaTickerDto dto = jsonMapper.treeToValue(root, DeltaTickerDto.class);
      if (dto.symbol() == null || dto.close() == null) {
        return new DeltaWsMessage.Ignored("ticker without symbol or price");
      }
      return new DeltaWsMessage.TickerUpdate(DeltaMapper.toTicker(dto));
    } catch (JacksonException e) {
      return new DeltaWsMessage.Ignored("ticker unreadable");
    }
  }

  /** Splits the acknowledged channels into accepted ones and ones refused with an error. */
  private DeltaWsMessage decodeSubscriptions(JsonNode root) {
    List<String> accepted = new ArrayList<>();
    List<String> refused = new ArrayList<>();
    for (JsonNode channel : root.path("channels").values()) {
      String name = channel.path("name").asString("");
      if (channel.has("error")) {
        refused.add(name);
      } else {
        accepted.add(name);
      }
    }
    return new DeltaWsMessage.Subscribed(List.copyOf(accepted), List.copyOf(refused));
  }

  /**
   * Maps an {@code l1_orderbook} payload. A side can be missing when the book is empty; the update
   * is still useful for the other side. Without a symbol it is ignored.
   */
  private DeltaWsMessage decodeTopOfBook(JsonNode root) {
    String symbol = root.path("symbol").asString(null);
    if (symbol == null) {
      return new DeltaWsMessage.Ignored("top of book without symbol");
    }
    return new DeltaWsMessage.TopOfBook(
        symbol,
        decimal(root.path("best_bid")),
        decimal(root.path("best_ask")),
        DeltaMapper.parseTimestamp(root.path("timestamp").asString(null)));
  }

  /** Maps an {@code all_trades} payload; a trade without symbol or price is ignored. */
  private DeltaWsMessage decodeTrade(JsonNode root) {
    String symbol = root.path("symbol").asString(null);
    BigDecimal price = decimal(root.path("price"));
    if (symbol == null || price == null) {
      return new DeltaWsMessage.Ignored("trade without symbol or price");
    }
    return new DeltaWsMessage.Trade(
        symbol, price, DeltaMapper.parseTimestamp(root.path("timestamp").asString(null)));
  }

  /**
   * Reads a price that Delta sends either as a JSON string or a number.
   *
   * @return the exact decimal, or {@code null} if missing, empty or not a number
   */
  private static BigDecimal decimal(JsonNode node) {
    if (node.isNumber()) {
      return node.decimalValue();
    }
    String text = node.asString(null);
    if (text == null || text.isBlank()) {
      return null;
    }
    try {
      return new BigDecimal(text.trim());
    } catch (NumberFormatException e) {
      return null;
    }
  }
}
