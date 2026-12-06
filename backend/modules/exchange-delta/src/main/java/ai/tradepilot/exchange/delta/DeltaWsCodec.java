package ai.tradepilot.exchange.delta;

import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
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
 * server answers with a {@code subscriptions} acknowledgement, then pushes {@code v2/ticker}
 * updates and a {@code heartbeat} every 30 seconds.
 */
final class DeltaWsCodec {

  /** Channel that pushes the full ticker (last, mark, best bid/ask, volume) per symbol. */
  static final String TICKER_CHANNEL = "v2/ticker";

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
   * Builds the subscribe request for ticker updates.
   *
   * @param symbols instrument symbols, for example {@code BTCUSD}
   * @return JSON text to send
   */
  String subscribeTickers(Collection<String> symbols) {
    ObjectNode message = jsonMapper.createObjectNode().put("type", "subscribe");
    ObjectNode channel = message.putObject("payload").putArray("channels").addObject();
    channel.put("name", TICKER_CHANNEL);
    symbols.forEach(channel.putArray("symbols")::add);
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
}
