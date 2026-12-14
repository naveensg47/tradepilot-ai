package ai.tradepilot.notification.telegram;

import ai.tradepilot.notification.AlertChannel;
import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertSettings;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends alerts with the Telegram Bot API method {@code sendMessage}
 * (https://core.telegram.org/bots/api#sendmessage). Free, no SDK: one HTTPS POST per message.
 *
 * <p>Messages go as plain text (no {@code parse_mode}), so text from the AI or the exchange can
 * never break the formatting or inject links. Link previews are off.
 */
@Component
public class TelegramChannel implements AlertChannel {

  private static final Logger log = LoggerFactory.getLogger(TelegramChannel.class);

  private final AlertSettings.Telegram settings;
  private final HttpClient client;
  private final JsonMapper json;

  /**
   * Creates the channel with its own HTTP client.
   *
   * @param settings alert settings; only {@code telegram} is used
   * @param json reads Telegram's answers
   */
  @Autowired
  public TelegramChannel(AlertSettings settings, JsonMapper json) {
    this(
        settings.telegram(),
        HttpClient.newBuilder().connectTimeout(settings.telegram().timeout()).build(),
        json);
  }

  /**
   * @param settings the bot
   * @param client HTTP client (tests pass a fake server's)
   * @param json reads Telegram's answers
   */
  TelegramChannel(AlertSettings.Telegram settings, HttpClient client, JsonMapper json) {
    this.settings = settings;
    this.client = client;
    this.json = json;
    log.info("Telegram alerts {}", settings.configured() ? "set up" : "not set up (no token)");
  }

  /** {@inheritDoc} */
  @Override
  public boolean configured() {
    return settings.configured();
  }

  /** {@inheritDoc} */
  @Override
  public void send(String text) {
    if (!configured()) {
      throw new AlertDeliveryException("Telegram is not set up", false);
    }
    Map<String, String> form = new LinkedHashMap<>();
    form.put("chat_id", settings.chatId());
    form.put("text", text);
    form.put("disable_web_page_preview", "true");
    HttpRequest request =
        HttpRequest.newBuilder(
                URI.create(settings.apiUrl() + "/bot" + settings.botToken() + "/sendMessage"))
            .timeout(settings.timeout())
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(encode(form)))
            .build();
    HttpResponse<String> response;
    try {
      response = client.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      // The exception text can hold the URL, and the URL holds the token: report the type only.
      throw new AlertDeliveryException(
          "Telegram unreachable (" + e.getClass().getSimpleName() + ")", true);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AlertDeliveryException("Interrupted while calling Telegram", true);
    }
    int status = response.statusCode();
    if (status / 100 == 2) {
      log.debug("Telegram accepted the message");
      return;
    }
    String why = "Telegram answered HTTP " + status + ": " + description(response.body());
    boolean retryable = status == 429 || status >= 500;
    throw new AlertDeliveryException(why, retryable);
  }

  /** Telegram's own reason ({@code description}), which never contains the token. */
  private String description(String body) {
    try {
      JsonNode node = json.readTree(body);
      JsonNode description = node.get("description");
      return description == null ? "no reason given" : description.asString();
    } catch (RuntimeException e) {
      return "unreadable answer";
    }
  }

  /** Encodes a form body. */
  private static String encode(Map<String, String> form) {
    return form.entrySet().stream()
        .map(e ->
            URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                + "="
                + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
        .collect(Collectors.joining("&"));
  }
}
