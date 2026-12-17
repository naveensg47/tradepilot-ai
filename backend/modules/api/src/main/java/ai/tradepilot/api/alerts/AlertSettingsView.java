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
 * @param canChange whether the signed-in account may change these and send a test (R13): only the
 *     account the phone commands act on, because alerts reach that trader's phone
 * @param setup which Telegram settings are filled in, never their values (R13)
 */
public record AlertSettingsView(
    boolean enabled, boolean configured, List<Item> alerts, boolean canChange, Setup setup) {

  /**
   * Telegram set-up, as yes or no only.
   *
   * @param botTokenSet a bot token is set in {@code .env}
   * @param chatIdSet a chat id is set in {@code .env}
   * @param commandsOn phone commands (/status, /panic...) are switched on
   */
  public record Setup(boolean botTokenSet, boolean chatIdSet, boolean commandsOn) {}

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
   * @param canChange whether this account may change them
   * @param setup Telegram set-up as yes or no
   * @return the view
   */
  static AlertSettingsView from(
      AlertService.Status status,
      Map<AlertType, Boolean> switches,
      boolean canChange,
      Setup setup) {
    List<Item> items =
        switches.entrySet().stream()
            .map(e ->
                new Item(
                    e.getKey().key(), e.getKey().label(), e.getKey().description(), e.getValue()))
            .toList();
    return new AlertSettingsView(status.enabled(), status.configured(), items, canChange, setup);
  }
}
