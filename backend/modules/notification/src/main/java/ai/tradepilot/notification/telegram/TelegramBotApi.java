package ai.tradepilot.notification.telegram;

import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertSettings;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one place that talks HTTP to the Telegram Bot API (https://core.telegram.org/bots/api). Both
 * the alert sender and the phone commands (ADR-0051) go through it, so the secret-safety rules live
 * in one class: the bot token is only ever part of the request path, and an error carries
 * Telegram's own {@code description} or the exception type, never the URL.
 *
 * <p>Not a Spring bean: {@link TelegramChannel} and {@link TelegramCommandListener} each build one
 * from the settings, so tests can pass a fake server's client.
 */
public final class TelegramBotApi {

  private final AlertSettings.Telegram settings;
  private final HttpClient client;
  private final JsonMapper json;

  /**
   * @param settings bot token, API URL and timeout
   * @param client HTTP client
   * @param json reads Telegram's answers
   */
  public TelegramBotApi(AlertSettings.Telegram settings, HttpClient client, JsonMapper json) {
    this.settings = settings;
    this.client = client;
    this.json = json;
  }

  /**
   * @return whether a bot token and a chat id are set
   */
  public boolean configured() {
    return settings.configured();
  }

  /**
   * @return the trader's chat id from {@code .env}
   */
  public String chatId() {
    return settings.chatId();
  }

  /**
   * Calls one Bot API method with a form body and the normal timeout.
   *
   * @param method method name, for example {@code sendMessage}
   * @param form form fields; values are sent as given
   * @return the {@code result} part of Telegram's answer
   * @throws AlertDeliveryException when the call failed; the message never holds the token
   */
  public JsonNode call(String method, Map<String, String> form) {
    return call(method, form, settings.timeout());
  }

  /**
   * Calls one Bot API method with a form body.
   *
   * @param method method name, for example {@code getUpdates}
   * @param form form fields; values are sent as given
   * @param timeout how long to wait for the answer (a long poll needs more than its own wait)
   * @return the {@code result} part of Telegram's answer
   * @throws AlertDeliveryException when the call failed; the message never holds the token
   */
  public JsonNode call(String method, Map<String, String> form, Duration timeout) {
    if (!configured()) {
      throw new AlertDeliveryException("Telegram is not set up", false);
    }
    HttpRequest request =
        HttpRequest.newBuilder(
                URI.create(settings.apiUrl() + "/bot" + settings.botToken() + "/" + method))
            .timeout(timeout)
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
      return result(response.body());
    }
    String why = "Telegram answered HTTP " + status + ": " + description(response.body());
    boolean retryable = status == 429 || status >= 500;
    throw new AlertDeliveryException(why, retryable);
  }

  /** The {@code result} field of a successful answer, or an empty object. */
  private JsonNode result(String body) {
    try {
      JsonNode node = json.readTree(body);
      JsonNode result = node == null ? null : node.get("result");
      return result == null ? json.createObjectNode() : result;
    } catch (RuntimeException e) {
      return json.createObjectNode();
    }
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
