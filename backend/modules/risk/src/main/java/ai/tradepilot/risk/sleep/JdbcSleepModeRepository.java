package ai.tradepilot.risk.sleep;

import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link SleepModeRepository} on table {@code sleep_mode}. Why the
 * table exists: the schedule, the away time and the end of a sleep in progress must survive a
 * restart, so a restart can never end sleep mode early.
 */
@Repository
public class JdbcSleepModeRepository implements SleepModeRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcSleepModeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<SleepSettings> find(UUID userId) {
    return jdbc.sql(
            """
            SELECT schedule_enabled, starts_at, ends_at, away_until, committed_until
            FROM sleep_mode WHERE user_id = :user
            """)
        .param("user", userId)
        .query((rs, i) ->
            new SleepSettings(
                rs.getBoolean("schedule_enabled"),
                rs.getObject("starts_at", LocalTime.class),
                rs.getObject("ends_at", LocalTime.class),
                instant(rs.getObject("away_until", OffsetDateTime.class)),
                instant(rs.getObject("committed_until", OffsetDateTime.class))))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(UUID userId, SleepSettings s, Instant at) {
    jdbc.sql(
            """
            INSERT INTO sleep_mode (user_id, schedule_enabled, starts_at, ends_at, away_until,
                committed_until, changed_at)
            VALUES (:user, :enabled, :start, :end, :away, :committed, :at)
            ON CONFLICT (user_id) DO UPDATE SET
                schedule_enabled = EXCLUDED.schedule_enabled,
                starts_at = EXCLUDED.starts_at,
                ends_at = EXCLUDED.ends_at,
                away_until = EXCLUDED.away_until,
                committed_until = GREATEST(sleep_mode.committed_until, EXCLUDED.committed_until),
                changed_at = EXCLUDED.changed_at
            """)
        .param("user", userId)
        .param("enabled", s.scheduleEnabled())
        .param("start", s.start())
        .param("end", s.end())
        .param("away", offset(s.awayUntil()))
        .param("committed", offset(s.committedUntil()))
        .param("at", offset(at))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void commit(UUID userId, Instant until, Instant at) {
    jdbc.sql(
            """
            UPDATE sleep_mode
            SET committed_until = GREATEST(committed_until, :until), changed_at = :at
            WHERE user_id = :user
            """)
        .param("user", userId)
        .param("until", offset(until))
        .param("at", offset(at))
        .update();
  }

  /** A database time as an instant, or {@code null}. */
  private static Instant instant(OffsetDateTime value) {
    return value == null ? null : value.toInstant();
  }

  /** An instant as a UTC database time, or {@code null}. */
  private static OffsetDateTime offset(Instant value) {
    return value == null ? null : value.atOffset(ZoneOffset.UTC);
  }
}
