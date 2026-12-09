package ai.tradepilot.context.calendar;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link EventCalendar} on table {@code economic_event}. Why the table
 * exists is documented on {@link EconomicEvent}.
 */
@Repository
public class JdbcEventCalendar implements EventCalendar {

  private static final Logger log = LoggerFactory.getLogger(JdbcEventCalendar.class);
  private static final String COLUMNS =
      "id, title, event_time, impact, source, created_by, created_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcEventCalendar(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<EconomicEvent> between(Instant from, Instant to) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM economic_event WHERE event_time BETWEEN :from AND :to"
                + " ORDER BY event_time, id")
        .param("from", utc(from))
        .param("to", utc(to))
        .query(JdbcEventCalendar::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public EconomicEvent add(EconomicEvent event) {
    Long id =
        jdbc.sql(
                "INSERT INTO economic_event (title, event_time, impact, source, created_by,"
                    + " created_at) VALUES (:title, :time, :impact, :source, :by, :at)"
                    + " RETURNING id")
            .param("title", event.title())
            .param("time", utc(event.eventTime()))
            .param("impact", event.impact().name())
            .param("source", event.source())
            .param("by", event.createdBy())
            .param("at", utc(event.createdAt()))
            .query(Long.class)
            .single();
    log.info(
        "Calendar event {} added: {} at {} ({})",
        id,
        event.title(),
        event.eventTime(),
        event.impact());
    return new EconomicEvent(
        id,
        event.title(),
        event.eventTime(),
        event.impact(),
        event.source(),
        event.createdBy(),
        event.createdAt());
  }

  /** {@inheritDoc} */
  @Override
  public Optional<EconomicEvent> find(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM economic_event WHERE id = :id")
        .param("id", id)
        .query(JdbcEventCalendar::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public boolean delete(long id) {
    int rows = jdbc.sql("DELETE FROM economic_event WHERE id = :id").param("id", id).update();
    if (rows > 0) {
      log.info("Calendar event {} deleted", id);
    }
    return rows > 0;
  }

  /** {@inheritDoc} */
  @Override
  public int syncFeed(List<FeedEvent> events, Instant lockedBefore, Instant syncedAt) {
    int written = 0;
    for (FeedEvent event : events) {
      written +=
          jdbc.sql(
                  "INSERT INTO economic_event (title, event_time, impact, source, external_id,"
                      + " created_at, synced_at) VALUES (:title, :time, :impact, 'FEED', :ext,"
                      + " :at, :at) ON CONFLICT (source, external_id) DO UPDATE SET"
                      + " title = EXCLUDED.title, event_time = EXCLUDED.event_time,"
                      + " impact = EXCLUDED.impact, synced_at = EXCLUDED.synced_at"
                      + " WHERE economic_event.event_time >= :locked")
              .param("title", event.title())
              .param("time", utc(event.eventTime()))
              .param("impact", event.impact().name())
              .param("ext", event.externalId())
              .param("at", utc(syncedAt))
              .param("locked", utc(lockedBefore))
              .update();
    }
    log.debug("Calendar feed sync wrote {} of {} events", written, events.size());
    return written;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> lastFeedSync() {
    return jdbc
        .sql("SELECT max(synced_at) FROM economic_event WHERE source = 'FEED'")
        .query((rs, n) -> rs.getObject(1, OffsetDateTime.class))
        .list()
        .stream()
        .filter(Objects::nonNull)
        .findFirst()
        .map(OffsetDateTime::toInstant);
  }

  /** Maps one row. */
  private static EconomicEvent map(ResultSet rs, int rowNum) throws SQLException {
    return new EconomicEvent(
        rs.getLong("id"),
        rs.getString("title"),
        rs.getObject("event_time", OffsetDateTime.class).toInstant(),
        EventImpact.valueOf(rs.getString("impact")),
        rs.getString("source"),
        rs.getObject("created_by", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }

  /** Converts an instant for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
