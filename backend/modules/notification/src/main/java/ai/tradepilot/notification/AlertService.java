package ai.tradepilot.notification;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Sends alerts the trader has switched on, and reads and changes those switches (Settings ›
 * Alerts). The one place that decides whether an alert goes out.
 */
@Service
public class AlertService {

  private static final Logger log = LoggerFactory.getLogger(AlertService.class);

  /** What happened to one alert. */
  public enum Outcome {
    /** Delivered. */
    SENT,
    /** Not sent: the trader switched this type off, or all alerts are off. */
    SWITCHED_OFF,
    /** Not sent: no bot token or chat id in {@code .env}. */
    NOT_CONFIGURED,
    /** Not sent now: the trader is in sleep mode; counted in the wake-up summary (ADR-0052). */
    HELD_FOR_MORNING
  }

  /** Added to every alert sent while the trader is in sleep mode. */
  static final String ASLEEP_HINT = "\n\n😴 Sleep mode is on. Send /panic to close everything.";

  /**
   * Whether alerts can go out, for the Settings page.
   *
   * @param enabled the master switch in {@code application.yml}
   * @param configured a bot token and chat id are set
   */
  public record Status(boolean enabled, boolean configured) {}

  /**
   * Which Telegram settings are filled in, never their values (R13).
   *
   * @param botTokenSet a bot token is set
   * @param chatIdSet a chat id is set
   */
  public record Credentials(boolean botTokenSet, boolean chatIdSet) {}

  private final AlertChannel channel;
  private final AlertPreferenceRepository preferences;
  private final AlertSettings settings;
  private final QuietHours quiet;
  private final Clock clock;
  private final DeliveryHealth health;

  /**
   * @param channel where alerts go (Telegram)
   * @param preferences the trader's switches
   * @param settings master switch and limits
   * @param quiet sleep mode: which alerts wait for the morning
   * @param clock time source
   * @param health delivery counters shown in Settings › Alerts (U15)
   */
  @Autowired
  public AlertService(
      AlertChannel channel,
      AlertPreferenceRepository preferences,
      AlertSettings settings,
      QuietHours quiet,
      Clock clock,
      DeliveryHealth health) {
    this.channel = channel;
    this.preferences = preferences;
    this.settings = settings;
    this.quiet = quiet;
    this.clock = clock;
    this.health = health;
  }

  /**
   * Same, with its own delivery counters; for tests written before U15.
   *
   * @param channel where alerts go (Telegram)
   * @param preferences the trader's switches
   * @param settings master switch and limits
   * @param quiet sleep mode: which alerts wait for the morning
   * @param clock time source
   */
  public AlertService(
      AlertChannel channel,
      AlertPreferenceRepository preferences,
      AlertSettings settings,
      QuietHours quiet,
      Clock clock) {
    this(channel, preferences, settings, quiet, clock, new DeliveryHealth(clock));
  }

  /**
   * Sends one alert if its type is switched on and the channel is set up.
   *
   * @param alert the alert
   * @return what happened
   * @throws AlertDeliveryException when it should have gone out but could not be delivered
   */
  public Outcome deliver(Alert alert) {
    return deliver(alert, new DeliveryReceipt());
  }

  /**
   * Sends one alert, skipping the parts a previous try already delivered (IR-07).
   *
   * @param alert the alert
   * @param receipt the parts already acknowledged; parts acknowledged now are added to it
   * @return what happened
   * @throws AlertDeliveryException when a part should have gone out but could not be delivered; the
   *     receipt keeps what did go out, so a retry with it never repeats a delivered part
   */
  public Outcome deliver(Alert alert, DeliveryReceipt receipt) {
    if (!settings.enabled() || !switches().get(alert.type())) {
      log.debug("Alert {} not sent: switched off", alert.type());
      return Outcome.SWITCHED_OFF;
    }
    if (!channel.configured()) {
      log.debug("Alert {} not sent: Telegram is not set up", alert.type());
      return Outcome.NOT_CONFIGURED;
    }
    String text = alert.text();
    if (quiet.asleep()) {
      if (!alert.type().unusual()) {
        quiet.hold(alert);
        return Outcome.HELD_FOR_MORNING;
      }
      text = new Alert(alert.type(), text + ASLEEP_HINT).text();
    }
    try {
      if (alert.hasChart()) {
        sendWithChart(alert, text, receipt);
      } else {
        sendText(text, receipt);
      }
    } catch (AlertDeliveryException e) {
      health.failed(e.retryable());
      throw e;
    }
    health.sent();
    log.info("Alert {} sent{}", alert.type(), alert.hasChart() ? " with a chart" : "");
    return Outcome.SENT;
  }

  /**
   * Sends the chart with the text as its caption. A text longer than the channel's caption limit
   * goes as the chart's first line, then as its own message, so nothing is lost (IR-06). When the
   * channel refuses the picture for good (not a network problem), the text alone still goes out, so
   * a chart can never cost the trader an alert. Each part is recorded in the receipt as soon as it
   * is acknowledged, so a retry after a failed text never sends the chart again (IR-07).
   */
  private void sendWithChart(Alert alert, String text, DeliveryReceipt receipt) {
    boolean fits = text.length() <= channel.captionLimit();
    if (receipt.has(DeliveryReceipt.Part.TEXT) && !receipt.has(DeliveryReceipt.Part.PHOTO)) {
      // The chart was refused and its text fallback went out: the alert is complete.
      return;
    }
    if (!receipt.has(DeliveryReceipt.Part.PHOTO)) {
      try {
        channel.sendPhoto(alert.chart(), Captions.caption(text, channel.captionLimit()));
        receipt.mark(DeliveryReceipt.Part.PHOTO);
      } catch (AlertDeliveryException e) {
        if (e.retryable()) {
          throw e;
        }
        log.warn(
            "Chart for alert {} refused ({}); sending the text only", alert.type(), e.getMessage());
        health.chartFallback();
        sendText(text, receipt);
        return;
      }
    } else {
      log.info("Chart for alert {} already delivered; sending only what is missing", alert.type());
    }
    if (!fits) {
      sendText(text, receipt);
    }
  }

  /** Sends the text part once: skipped when a previous try already delivered it. */
  private void sendText(String text, DeliveryReceipt receipt) {
    if (receipt.has(DeliveryReceipt.Part.TEXT)) {
      return;
    }
    channel.send(text);
    receipt.mark(DeliveryReceipt.Part.TEXT);
  }

  /**
   * Sends a message at once, whatever the switches and sleep mode say; for the wake-up summary.
   * Nothing is sent when alerts are off or Telegram is not set up.
   *
   * @param text the message
   * @throws AlertDeliveryException when it could not be delivered
   */
  public void deliverNow(String text) {
    if (!settings.enabled() || !channel.configured()) {
      return;
    }
    try {
      channel.send(new Alert(AlertType.MORNING_REPORT, text).text());
    } catch (AlertDeliveryException e) {
      health.failed(e.retryable());
      throw e;
    }
    health.sent();
    log.info("Wake-up summary sent");
  }

  /**
   * Sends a test message whatever the switches say, so the trader can check the set-up.
   *
   * @throws AlertDeliveryException when Telegram is not set up or refused the message
   */
  public void sendTest() {
    if (!channel.configured()) {
      throw new AlertDeliveryException(
          "Telegram is not set up: add TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID to .env and"
              + " restart.",
          false);
    }
    channel.send(
        "✅ TradePilot test message. Alerts reach this chat. Choose which ones in Settings ›"
            + " Alerts.");
    log.info("Test alert sent");
  }

  /**
   * Every alert type and whether it is on: the stored choice, else the type's default.
   *
   * @return one entry per type, in declaration order
   */
  public Map<AlertType, Boolean> switches() {
    Map<AlertType, Boolean> stored = preferences.stored();
    Map<AlertType, Boolean> out = new EnumMap<>(AlertType.class);
    for (AlertType type : AlertType.values()) {
      out.put(type, stored.getOrDefault(type, type.onByDefault()));
    }
    return out;
  }

  /**
   * Changes some switches; types left out keep their value.
   *
   * @param changes new values
   * @return every switch after the change
   */
  public Map<AlertType, Boolean> update(Map<AlertType, Boolean> changes) {
    changes.forEach((type, on) -> {
      preferences.save(type, on, clock.instant());
      log.info("Alert {} switched {}", type, on ? "on" : "off");
    });
    return switches();
  }

  /**
   * @return how delivery has gone since the server started (U15); no text, chat id or token
   */
  public DeliveryHealth.Snapshot delivery() {
    return health.snapshot();
  }

  /**
   * @return whether alerts can go out
   */
  public Status status() {
    return new Status(settings.enabled(), channel.configured());
  }

  /**
   * @return which Telegram settings are filled in; holds no token or chat id
   */
  public Credentials credentials() {
    AlertSettings.Telegram t = settings.telegram();
    return new Credentials(!t.botToken().isBlank(), !t.chatId().isBlank());
  }
}
