package ai.tradepilot.exchange.delta;

import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
 * <p>Three channels are combined because no single one is both complete and fast (ADR-0020):
 *
 * <ul>
 *   <li>{@code v2/ticker}: everything (last, mark, bid/ask, volume) but only every 5 seconds.
 *   <li>{@code l1_orderbook}: best bid and ask, as soon as they change (up to 10 per second).
 *   <li>{@code all_trades}: every execution the moment it happens, so the freshest last price.
 * </ul>
 */
final class DeltaWsCodec {

  /** Channel that pushes the full ticker (last, mark, best bid/ask, volume) every 5 seconds. */
  static final String TICKER_CHANNEL = "v2/ticker";

  /** Channel that pushes the best bid and ask whenever they change. */
  static final String TOP_OF_BOOK_CHANNEL = "l1_orderbook";

  /** Channel that pushes every trade execution. */
  static final String TRADES_CHANNEL = "all_trades";

  /** Snapshot of recent trades sent once after subscribing to {@link #TRADES_CHANNEL}. */
  static final String TRADES_SNAPSHOT = "all_trades_snapshot";

  /** Channels subscribed for every followed symbol, slowest and most complete first. */
  static final List<String> CHANNELS = List.of(TICKER_CHANNEL, TOP_OF_BOOK_CHANNEL, TRADES_CHANNEL);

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
   * Builds one subscribe request for all {@link #CHANNELS} of the given symbols.
   *
   * @param symbols instrument symbols, for example {@code BTCUSD}
   * @return JSON text to send
   */
  String subscribeMarketData(Collection<String> symbols) {
    ObjectNode message = jsonMapper.createObjectNode().put("type", "subscribe");
    var channels = message.putObject("payload").putArray("channels");
    for (String name : CHANNELS) {
      ObjectNode channel = channels.addObject().put("name", name);
      symbols.forEach(channel.putArray("symbols")::add);
    }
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
    return switch (type) {
      case TICKER_CHANNEL -> decodeTicker(root);
      case TOP_OF_BOOK_CHANNEL -> decodeTopOfBook(root);
      case TRADES_CHANNEL -> decodeTrade(root);
      case "heartbeat" -> new DeltaWsMessage.Heartbeat();
      case "subscriptions" -> decodeSubscriptions(root);
      case "error" -> new DeltaWsMessage.ServerError(root.toString());
      default -> new DeltaWsMessage.Ignored(type);
    };
  }

  /** Maps a ticker payload; a ticker without symbol or price is ignored rather than cached. */
  private DeltaWsMessage decodeTicker(JsonNode root) {
    try {
      DeltaTickerDto dto = jsonMapper.treeToValue(root, DeltaTickerDto.class);
      if (dto.symbol() == null || dto.close() == null) {
        return new DeltaWsMessage.Ignored("v2/ticker without symbol or price");
      }
      return new DeltaWsMessage.TickerUpdate(DeltaMapper.toTicker(dto));
    } catch (JacksonException e) {
      return new DeltaWsMessage.Ignored("v2/ticker unreadable");
    }
  }

  /** Reads the acknowledged channel names; a channel carrying an error turns into an error. */
  private DeltaWsMessage decodeSubscriptions(JsonNode root) {
    List<String> names = new ArrayList<>();
    for (JsonNode channel : root.path("channels").values()) {
      if (channel.has("error")) {
        return new DeltaWsMessage.ServerError(channel.toString());
      }
      names.add(channel.path("name").asString(""));
    }
    return new DeltaWsMessage.Subscribed(List.copyOf(names));
  }

  /**
   * Maps an {@code l1_orderbook} payload. A side can be missing when the book is empty; the update
   * is still useful for the other side. Without a symbol it is ignored.
   */
  private DeltaWsMessage decodeTopOfBook(JsonNode root) {
    String symbol = root.path("symbol").asString(null);
    if (symbol == null) {
      return new DeltaWsMessage.Ignored("l1_orderbook without symbol");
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
      return new DeltaWsMessage.Ignored("all_trades without symbol or price");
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
