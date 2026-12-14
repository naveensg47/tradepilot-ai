package ai.tradepilot.api.alerts;

import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.AlertType;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settings › Alerts (ADR-0050): which Telegram alerts are sent, and a test message to check the
 * set-up. Requires a signed-in user, like every other setting.
 */
@RestController
@RequestMapping("/api/v1/alerts")
public class AlertSettingsController {

  private static final Logger log = LoggerFactory.getLogger(AlertSettingsController.class);

  private final AlertService alerts;

  /**
   * @param alerts the alert switches and sender
   */
  public AlertSettingsController(AlertService alerts) {
    this.alerts = alerts;
  }

  /**
   * Every alert type, whether it is on, and whether Telegram is set up.
   *
   * @return the settings
   */
  @GetMapping("/settings")
  public AlertSettingsView get() {
    return AlertSettingsView.from(alerts.status(), alerts.switches());
  }

  /**
   * Switches alerts on or off. Keys left out keep their value.
   *
   * @param body {@code {"values": {"tradeOpened": true, "readyArmed": false}}}
   * @return the settings after the change
   * @throws ResponseStatusException 400 for an empty request or an unknown key
   */
  @PutMapping("/settings")
  public AlertSettingsView put(@RequestBody UpdateRequest body) {
    if (body == null || body.values() == null || body.values().isEmpty()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "values must not be empty");
    }
    Map<AlertType, Boolean> changes = new EnumMap<>(AlertType.class);
    try {
      body.values()
          .forEach((key, on) -> {
            if (on == null) {
              throw new IllegalArgumentException("No value for " + key);
            }
            changes.put(AlertType.fromKey(key), on);
          });
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    return AlertSettingsView.from(alerts.status(), alerts.update(changes));
  }

  /**
   * Sends a test message to the configured Telegram chat, whatever the switches say.
   *
   * @return {@code {"sent": true}}
   * @throws ResponseStatusException 409 when Telegram is not set up, 502 when Telegram refused or
   *     could not be reached; the reason is safe to show (it never holds the token)
   */
  @PostMapping("/test")
  public Map<String, Boolean> test() {
    try {
      alerts.sendTest();
      return Map.of("sent", true);
    } catch (AlertDeliveryException e) {
      log.warn("Test alert failed: {}", e.getMessage());
      HttpStatus status =
          alerts.status().configured() ? HttpStatus.BAD_GATEWAY : HttpStatus.CONFLICT;
      throw new ResponseStatusException(status, e.getMessage());
    }
  }

  /**
   * Request body of {@link #put}.
   *
   * @param values new value per alert key
   */
  public record UpdateRequest(Map<String, Boolean> values) {}
}
