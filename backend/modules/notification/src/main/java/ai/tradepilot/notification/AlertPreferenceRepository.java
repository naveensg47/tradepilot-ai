package ai.tradepilot.notification;

import java.time.Instant;
import java.util.Map;

/**
 * Storage of the trader's alert switches (table {@code alert_preference}). A type with no row uses
 * {@link AlertType#onByDefault()}.
 */
public interface AlertPreferenceRepository {

  /**
   * The switches the trader has changed.
   *
   * @return stored value per type; types never changed are absent
   */
  Map<AlertType, Boolean> stored();

  /**
   * Stores one switch.
   *
   * @param type the alert
   * @param enabled on or off
   * @param at when it was changed
   */
  void save(AlertType type, boolean enabled, Instant at);
}
