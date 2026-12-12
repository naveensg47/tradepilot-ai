package ai.tradepilot.signal.pipeline;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link WeekendPauseRepository} on table {@code weekend_pause}. Why
 * the table exists: weekend markets are thin, so new trades pause by default; the trader's switch
 * must survive a restart. One row.
 */
@Repository
public class JdbcWeekendPauseRepository implements WeekendPauseRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcWeekendPauseRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Boolean> find() {
    return jdbc.sql("SELECT enabled FROM weekend_pause WHERE id = 1")
        .query(Boolean.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(boolean enabled, Instant at) {
    jdbc.sql(
            """
            INSERT INTO weekend_pause (id, enabled, changed_at) VALUES (1, :enabled, :at)
            ON CONFLICT (id) DO UPDATE SET enabled = EXCLUDED.enabled,
                changed_at = EXCLUDED.changed_at
            """)
        .param("enabled", enabled)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
