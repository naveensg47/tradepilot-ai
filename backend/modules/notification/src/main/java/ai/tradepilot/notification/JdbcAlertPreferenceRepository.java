package ai.tradepilot.notification;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link AlertPreferenceRepository} on table {@code alert_preference}
 * (Flyway V29).
 *
 * <p><b>Why the table exists:</b> the trader chooses which alerts reach the phone, and the choice
 * must survive a restart. One row per alert type the trader has changed; a missing row means the
 * type's default.
 */
@Repository
public class JdbcAlertPreferenceRepository implements AlertPreferenceRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcAlertPreferenceRepository.class);

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcAlertPreferenceRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} Rows with a type this version does not know are skipped. */
  @Override
  public Map<AlertType, Boolean> stored() {
    Map<AlertType, Boolean> out = new EnumMap<>(AlertType.class);
    jdbc.sql("SELECT alert_type, enabled FROM alert_preference")
        .query(rs -> {
          String key = rs.getString("alert_type");
          try {
            out.put(AlertType.fromKey(key), rs.getBoolean("enabled"));
          } catch (IllegalArgumentException e) {
            log.warn("Ignoring stored alert switch for unknown type {}", key);
          }
        });
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public void save(AlertType type, boolean enabled, Instant at) {
    jdbc.sql(
            """
            INSERT INTO alert_preference (alert_type, enabled, changed_at)
            VALUES (:type, :enabled, :at)
            ON CONFLICT (alert_type) DO UPDATE
                SET enabled = EXCLUDED.enabled, changed_at = EXCLUDED.changed_at
            """)
        .param("type", type.key())
        .param("enabled", enabled)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
