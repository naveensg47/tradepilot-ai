package ai.tradepilot.notification.telegram;

import ai.tradepilot.notification.command.Incoming;
import java.time.Instant;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * Reads one Telegram {@code Update} (https://core.telegram.org/bots/api#update) into an {@link
 * Incoming}. Only text messages and inline button presses are read; everything else (stickers,
 * edits, joins) is skipped.
 */
final class TelegramUpdates {

  private TelegramUpdates() {}

  /**
   * @param update one element of {@code getUpdates}' result
   * @return the command or button press, or empty when it is neither
   */
  static Optional<Incoming> read(JsonNode update) {
    JsonNode message = update.get("message");
    if (message != null && message.hasNonNull("text")) {
      JsonNode chat = message.path("chat");
      return Optional.of(
          new Incoming.Command(
              chat.path("id").asLong(),
              chat.path("type").asString(""),
              message.path("from").path("id").asLong(),
              message.get("text").asString(),
              Instant.ofEpochSecond(message.path("date").asLong())));
    }
    JsonNode press = update.get("callback_query");
    if (press != null && press.has("message")) {
      JsonNode pressed = press.get("message");
      JsonNode chat = pressed.path("chat");
      return Optional.of(
          new Incoming.ButtonPress(
              press.path("id").asString(""),
              chat.path("id").asLong(),
              chat.path("type").asString(""),
              press.path("from").path("id").asLong(),
              pressed.path("message_id").asLong(),
              press.path("data").asString("")));
    }
    return Optional.empty();
  }
}
