package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Ticker;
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

  /** A server heartbeat; proves the connection is alive while no ticks arrive. */
  record Heartbeat() implements DeltaWsMessage {}

  /**
   * Acknowledgement of a subscribe request.
   *
   * @param channels channel names the server confirmed
   */
  record Subscribed(List<String> channels) implements DeltaWsMessage {}

  /**
   * An error reported by the server, for example an unknown symbol.
   *
   * @param detail raw error text for the log
   */
  record ServerError(String detail) implements DeltaWsMessage {}

  /**
   * Any other message, kept only for debug logging.
   *
   * @param type the message's {@code type} field, or {@code unknown}
   */
  record Ignored(String type) implements DeltaWsMessage {}
}
