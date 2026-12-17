package ai.tradepilot.notification.telegram;

import ai.tradepilot.notification.AlertChannel;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.Captions;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends alerts with the Telegram Bot API method {@code sendMessage}
 * (https://core.telegram.org/bots/api#sendmessage). Free, no SDK: one HTTPS POST per message.
 *
 * <p>The HTTP call and its secret-safety rules are in {@link TelegramBotApi}. Messages go as plain
 * text (no {@code parse_mode}), so text from the AI or the exchange can never break the formatting
 * or inject links. Link previews are off.
 */
@Component
public class TelegramChannel implements AlertChannel {

  private static final Logger log = LoggerFactory.getLogger(TelegramChannel.class);

  /** Telegram's limit on a photo caption. */
  static final int CAPTION_LIMIT = 1024;

  private final AlertSettings.Telegram settings;
  private final TelegramBotApi api;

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
    this.api = new TelegramBotApi(settings, client, json);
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
    Map<String, String> form = new LinkedHashMap<>();
    form.put("chat_id", settings.chatId());
    form.put("text", text);
    form.put("disable_web_page_preview", "true");
    api.call("sendMessage", form);
    log.debug("Telegram accepted the message");
  }

  /**
   * {@inheritDoc}
   *
   * @return Telegram's caption limit, 1024
   */
  @Override
  public int captionLimit() {
    return CAPTION_LIMIT;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Telegram allows captions of up to 1024 characters. The caller sends a longer text as its own
   * message (IR-06/07); a caption that is still too long is cut here on a character boundary, so
   * Telegram never refuses the picture for its caption.
   */
  @Override
  public void sendPhoto(byte[] png, String text) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("chat_id", settings.chatId());
    form.put("caption", Captions.caption(text, CAPTION_LIMIT));
    api.upload("sendPhoto", form, "photo", "trade.png", png);
    log.debug("Telegram accepted the chart ({} bytes)", png.length);
  }
}
