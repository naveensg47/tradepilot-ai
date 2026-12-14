package ai.tradepilot.notification;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    NOT_CONFIGURED
  }

  /**
   * Whether alerts can go out, for the Settings page.
   *
   * @param enabled the master switch in {@code application.yml}
   * @param configured a bot token and chat id are set
   */
  public record Status(boolean enabled, boolean configured) {}

  private final AlertChannel channel;
  private final AlertPreferenceRepository preferences;
  private final AlertSettings settings;
  private final Clock clock;

  /**
   * @param channel where alerts go (Telegram)
   * @param preferences the trader's switches
   * @param settings master switch and limits
   * @param clock time source
   */
  public AlertService(
      AlertChannel channel,
      AlertPreferenceRepository preferences,
      AlertSettings settings,
      Clock clock) {
    this.channel = channel;
    this.preferences = preferences;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Sends one alert if its type is switched on and the channel is set up.
   *
   * @param alert the alert
   * @return what happened
   * @throws AlertDeliveryException when it should have gone out but could not be delivered
   */
  public Outcome deliver(Alert alert) {
    if (!settings.enabled() || !switches().get(alert.type())) {
      log.debug("Alert {} not sent: switched off", alert.type());
      return Outcome.SWITCHED_OFF;
    }
    if (!channel.configured()) {
      log.debug("Alert {} not sent: Telegram is not set up", alert.type());
      return Outcome.NOT_CONFIGURED;
    }
    channel.send(alert.text());
    log.info("Alert {} sent", alert.type());
    return Outcome.SENT;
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
   * @return whether alerts can go out
   */
  public Status status() {
    return new Status(settings.enabled(), channel.configured());
  }
}
