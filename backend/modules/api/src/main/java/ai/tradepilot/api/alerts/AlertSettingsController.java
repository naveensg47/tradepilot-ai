package ai.tradepilot.api.alerts;

import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.notification.command.CommandAccount;
import ai.tradepilot.notification.command.CommandSettings;
import java.security.Principal;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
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
 * set-up. Any signed-in account may read them; only the account the phone commands act on (the
 * exchange owner, or the only account) may change them or send a test, because the alerts go to
 * that trader's phone (R13). The token and chat id are never returned, only whether they are set.
 */
@RestController
@RequestMapping("/api/v1/alerts")
public class AlertSettingsController {

  private static final Logger log = LoggerFactory.getLogger(AlertSettingsController.class);

  private final AlertService alerts;
  private final CommandAccount account;
  private final CommandSettings commands;

  /**
   * @param alerts the alert switches and sender
   * @param account the account whose phone gets the alerts
   * @param commands whether phone commands are on
   */
  public AlertSettingsController(
      AlertService alerts, CommandAccount account, CommandSettings commands) {
    this.alerts = alerts;
    this.account = account;
    this.commands = commands;
  }

  /**
   * Every alert type, whether it is on, whether Telegram is set up, and whether this account may
   * change them.
   *
   * @param principal signed-in user
   * @return the settings
   */
  @GetMapping("/settings")
  public AlertSettingsView get(Principal principal) {
    return view(canChange(principal));
  }

  /**
   * Switches alerts on or off. Keys left out keep their value.
   *
   * @param body {@code {"values": {"tradeOpened": true, "readyArmed": false}}}
   * @return the settings after the change
   * @throws ResponseStatusException 400 for an empty request or an unknown key, 403 for an account
   *     whose phone does not get the alerts
   */
  @PutMapping("/settings")
  public AlertSettingsView put(Principal principal, @RequestBody UpdateRequest body) {
    requireAlertAccount(principal);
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
    Map<AlertType, Boolean> after = alerts.update(changes);
    log.info("Alert switches changed by {}: {}", principal.getName(), changes);
    return AlertSettingsView.from(alerts.status(), after, true, setup());
  }

  /**
   * Sends a test message to the configured Telegram chat, whatever the switches say.
   *
   * @return {@code {"sent": true}}
   * @param principal signed-in user
   * @throws ResponseStatusException 403 for an account whose phone does not get the alerts, 409
   *     when Telegram is not set up, 502 when Telegram refused or could not be reached; the reason
   *     is safe to show (it never holds the token)
   */
  @PostMapping("/test")
  public Map<String, Boolean> test(Principal principal) {
    requireAlertAccount(principal);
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
   * How Telegram delivery has gone since the server started (R18, U15): counts, the last send and
   * the last failure as a kind, never message text, chat id or token. Only for the account whose
   * phone gets the alerts, so no other account sees its delivery.
   *
   * @param principal signed-in user
   * @return the delivery health
   * @throws ResponseStatusException 403 for any other account
   */
  @GetMapping("/delivery")
  public DeliveryHealthView delivery(Principal principal) {
    requireAlertAccount(principal);
    return DeliveryHealthView.from(alerts.status(), alerts.delivery());
  }

  /** The view for an account. */
  private AlertSettingsView view(boolean canChange) {
    return AlertSettingsView.from(alerts.status(), alerts.switches(), canChange, setup());
  }

  /** Telegram set-up as yes or no. */
  private AlertSettingsView.Setup setup() {
    AlertService.Credentials c = alerts.credentials();
    return new AlertSettingsView.Setup(c.botTokenSet(), c.chatIdSet(), commands.enabled());
  }

  /** Whether this account is the one whose phone gets the alerts. */
  private boolean canChange(Principal principal) {
    UUID user;
    try {
      user = UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      return false;
    }
    return account.resolve().filter(user::equals).isPresent();
  }

  /** Lets only the alert account through. */
  private void requireAlertAccount(Principal principal) {
    if (!canChange(principal)) {
      log.warn(
          "Alert change refused for {}: not the account that gets the alerts", principal.getName());
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN,
          "Only the account that gets the Telegram alerts can change them. With more than one"
              + " account, set TRADEPILOT_TRADING_EXCHANGE_OWNER_ID to choose it.");
    }
  }

  /**
   * Request body of {@link #put}.
   *
   * @param values new value per alert key
   */
  public record UpdateRequest(Map<String, Boolean> values) {}
}
