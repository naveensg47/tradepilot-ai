package ai.tradepilot.api.alerts;

import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.AlertType;
import java.util.List;
import java.util.Map;

/**
 * Settings › Alerts as the page shows it.
 *
 * @param enabled alerts are switched on in the server configuration
 * @param configured a Telegram bot token and chat id are set in {@code .env}
 * @param alerts one row per alert type, in a fixed order
 */
public record AlertSettingsView(boolean enabled, boolean configured, List<Item> alerts) {

  /**
   * One alert type.
   *
   * @param key stable key, used in the update request
   * @param label short name
   * @param description one plain sentence
   * @param enabled whether it is sent
   */
  public record Item(String key, String label, String description, boolean enabled) {}

  /**
   * Builds the view.
   *
   * @param status whether alerts can go out
   * @param switches every type and whether it is on
   * @return the view
   */
  static AlertSettingsView from(AlertService.Status status, Map<AlertType, Boolean> switches) {
    List<Item> items =
        switches.entrySet().stream()
            .map(e ->
                new Item(
                    e.getKey().key(), e.getKey().label(), e.getKey().description(), e.getValue()))
            .toList();
    return new AlertSettingsView(status.enabled(), status.configured(), items);
  }
}
