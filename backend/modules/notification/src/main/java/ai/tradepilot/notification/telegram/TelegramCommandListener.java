package ai.tradepilot.notification.telegram;

import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.command.BotReplies;
import ai.tradepilot.notification.command.CommandHandler;
import ai.tradepilot.notification.command.CommandSettings;
import ai.tradepilot.notification.command.Incoming;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Listens for the trader's phone commands with Telegram's long poll ({@code getUpdates}) and hands
 * each one to the {@link CommandHandler} (ADR-0051).
 *
 * <p>Why a long poll and not a webhook: a webhook needs a public HTTPS address, which a laptop does
 * not have. A long poll is one outgoing request that Telegram holds open until a message arrives
 * (up to {@code poll-wait}), so a command is seen within a second at no cost.
 *
 * <p>It runs on its own virtual thread, never on the scheduler, so a held request can never delay
 * the trade manager or the alert poller. It only starts when alerts and commands are on and a bot
 * token and chat id are set. Telegram allows one reader per bot: a second running copy of the app
 * gets HTTP 409, which is logged with what to do.
 */
@Component
public class TelegramCommandListener implements SmartLifecycle, BotReplies {

  private static final Logger log = LoggerFactory.getLogger(TelegramCommandListener.class);

  private static final Duration FIRST_BACKOFF = Duration.ofSeconds(5);
  private static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

  private final TelegramBotApi api;
  private final CommandHandler handler;
  private final AlertSettings alertSettings;
  private final CommandSettings settings;
  private final JsonMapper json;
  private volatile boolean running;
  private volatile Thread worker;
  private long offset;

  /**
   * @param alertSettings the bot and the master switch
   * @param settings poll wait and the commands switch
   * @param handler answers the commands
   * @param json builds button markup and reads updates
   */
  @Autowired
  public TelegramCommandListener(
      AlertSettings alertSettings,
      CommandSettings settings,
      CommandHandler handler,
      JsonMapper json) {
    this(
        new TelegramBotApi(
            alertSettings.telegram(),
            HttpClient.newBuilder().connectTimeout(alertSettings.telegram().timeout()).build(),
            json),
        alertSettings,
        settings,
        handler,
        json);
  }

  /**
   * @param api the Bot API (tests pass one pointing at a fake server)
   * @param alertSettings the bot and the master switch
   * @param settings poll wait and the commands switch
   * @param handler answers the commands
   * @param json builds button markup and reads updates
   */
  TelegramCommandListener(
      TelegramBotApi api,
      AlertSettings alertSettings,
      CommandSettings settings,
      CommandHandler handler,
      JsonMapper json) {
    this.api = api;
    this.alertSettings = alertSettings;
    this.settings = settings;
    this.handler = handler;
    this.json = json;
  }

  /** Starts listening when everything it needs is set up; otherwise logs why not. */
  @Override
  public void start() {
    if (!alertSettings.enabled() || !settings.enabled()) {
      log.info("Telegram phone commands off (alerts or commands switched off)");
      return;
    }
    if (!api.configured()) {
      log.info("Telegram phone commands not set up (no bot token or chat id)");
      return;
    }
    running = true;
    worker = Thread.ofVirtual().name("telegram-commands").start(this::listen);
    log.info("Telegram phone commands listening: /status, /debrief, /whatif, /panic, /help");
  }

  /** Stops listening; an open long poll is interrupted. */
  @Override
  public void stop() {
    running = false;
    Thread t = worker;
    if (t != null) {
      t.interrupt();
    }
  }

  /** {@inheritDoc} */
  @Override
  public boolean isRunning() {
    return running;
  }

  /** The loop: poll, handle, repeat; waits longer after each failure in a row. */
  private void listen() {
    registerCommandMenu();
    Duration backoff = FIRST_BACKOFF;
    while (running) {
      try {
        pollOnce();
        backoff = FIRST_BACKOFF;
      } catch (AlertDeliveryException e) {
        if (!running) {
          break;
        }
        if (e.getMessage().contains("HTTP 409")) {
          log.error(
              "Telegram refused to deliver commands: {}. Another copy of the app (or a webhook)"
                  + " is reading this bot; stop it so only one reads.",
              e.getMessage());
        } else {
          log.warn("Telegram command poll failed: {}; trying again in {}", e.getMessage(), backoff);
        }
        sleep(backoff);
        backoff =
            backoff.multipliedBy(2).compareTo(MAX_BACKOFF) > 0
                ? MAX_BACKOFF
                : backoff.multipliedBy(2);
      }
    }
    log.info("Telegram phone commands stopped");
  }

  /**
   * One long poll: waits up to {@code poll-wait} for new messages and handles them in order. The
   * offset moves past each update before it is handled, so one that fails is never retried in a
   * loop (Telegram forgets an update once a later offset is asked for).
   */
  void pollOnce() {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("offset", Long.toString(offset));
    form.put("timeout", Long.toString(settings.pollWait().toSeconds()));
    form.put("allowed_updates", "[\"message\",\"callback_query\"]");
    JsonNode updates =
        api.call("getUpdates", form, settings.pollWait().plus(alertSettings.telegram().timeout()));
    for (JsonNode update : updates) {
      offset = Math.max(offset, update.path("update_id").asLong() + 1);
      Optional<Incoming> incoming = TelegramUpdates.read(update);
      if (incoming.isEmpty()) {
        continue;
      }
      try {
        handler.handle(incoming.get(), this);
      } catch (RuntimeException e) {
        log.error("Telegram command could not be handled", e);
        trySend("Sorry, that did not work: " + e.getMessage());
      }
    }
  }

  /** Shows the commands in the phone's command menu; not needed to work. */
  private void registerCommandMenu() {
    ArrayNode commands = json.createArrayNode();
    commands.add(command("status", "Autopilot on? Today's result, what is open"));
    commands.add(command("debrief", "The latest morning report"));
    commands.add(command("whatif", "The week's calls replayed under other rules"));
    commands.add(command("panic", "Close everything and stop the autopilot"));
    commands.add(command("help", "What I can do"));
    try {
      api.call("setMyCommands", Map.of("commands", commands.toString()));
    } catch (AlertDeliveryException e) {
      log.warn("Could not set the Telegram command menu: {}", e.getMessage());
    }
  }

  /** One entry of the command menu. */
  private ObjectNode command(String name, String description) {
    return json.createObjectNode().put("command", name).put("description", description);
  }

  /** {@inheritDoc} */
  @Override
  public void send(String text) {
    api.call("sendMessage", message(text));
  }

  /** {@inheritDoc} */
  @Override
  public void sendWithButtons(String text, List<Button> buttons) {
    ArrayNode rows = json.createArrayNode();
    for (Button b : buttons) {
      rows.addArray().addObject().put("text", b.label()).put("callback_data", b.data());
    }
    ObjectNode markup = json.createObjectNode();
    markup.set("inline_keyboard", rows);
    Map<String, String> form = message(text);
    form.put("reply_markup", markup.toString());
    api.call("sendMessage", form);
  }

  /** {@inheritDoc} */
  @Override
  public void answerPress(String pressId, String text) {
    try {
      api.call("answerCallbackQuery", Map.of("callback_query_id", pressId, "text", text));
    } catch (AlertDeliveryException e) {
      // Only the spinner on the phone is affected; carry on with the real work.
      log.warn("Could not answer a Telegram button press: {}", e.getMessage());
    }
  }

  /** {@inheritDoc} */
  @Override
  public void replace(long messageId, String text) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("chat_id", api.chatId());
    form.put("message_id", Long.toString(messageId));
    form.put("text", text);
    try {
      // Editing without reply_markup also removes the buttons.
      api.call("editMessageText", form);
    } catch (AlertDeliveryException e) {
      log.warn("Could not update a Telegram message: {}", e.getMessage());
    }
  }

  /** A plain-text message to the trader's chat. */
  private Map<String, String> message(String text) {
    Map<String, String> form = new LinkedHashMap<>();
    form.put("chat_id", api.chatId());
    form.put("text", text);
    form.put("disable_web_page_preview", "true");
    return form;
  }

  /** Sends without throwing; used to report a failure. */
  private void trySend(String text) {
    try {
      send(text);
    } catch (AlertDeliveryException e) {
      log.warn("Could not send a Telegram answer: {}", e.getMessage());
    }
  }

  /** Waits, or returns early when stopped. */
  private void sleep(Duration d) {
    try {
      Thread.sleep(d);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      running = false;
    }
  }
}
