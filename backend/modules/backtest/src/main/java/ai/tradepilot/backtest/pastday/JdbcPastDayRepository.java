package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@link PastDayRepository} on PostgreSQL (table of Flyway V88, ADR-0200). */
@Repository
public class JdbcPastDayRepository implements PastDayRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the answers
   */
  public JdbcPastDayRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Rows written before a number field existed must stay readable.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Long> create(PastDayRun run, Instant at) {
    return jdbc.sql(
            """
            INSERT INTO past_day_ai (user_id, market, day, every_minutes, questions, status, model,
                                     version, expected_usd, created_at)
            VALUES (:user, :market, :day, :every, :questions, 'WAITING', :model, :version,
                    :expected, :at)
            ON CONFLICT DO NOTHING
            RETURNING id
            """)
        .param("user", run.userId())
        .param("market", run.market())
        .param("day", run.day())
        .param("every", run.everyMinutes())
        .param("questions", run.questions())
        .param("model", run.model())
        .param("version", run.version())
        .param("expected", run.expectedUsd())
        .param("at", utc(at))
        .query(Long.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<PastDayRun> newest(UUID userId, String market, LocalDate day) {
    return jdbc.sql(
            """
            SELECT * FROM past_day_ai
             WHERE user_id = :user AND market = :market AND day = :day
             ORDER BY id DESC LIMIT 1
            """)
        .param("user", userId)
        .param("market", market)
        .param("day", day)
        .query((rs, row) -> run(rs))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<PastDayRun> waiting() {
    return jdbc.sql("SELECT * FROM past_day_ai WHERE status = 'WAITING' ORDER BY id")
        .query((rs, row) -> run(rs))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<PastDayRun> open() {
    return jdbc.sql(
            "SELECT * FROM past_day_ai WHERE sent_at IS NOT NULL AND ended_at IS NULL ORDER BY id")
        .query((rs, row) -> run(rs))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public boolean reserve(long id, BigDecimal reservedUsd, Instant at) {
    return jdbc.sql(
                """
                UPDATE past_day_ai
                   SET status = 'ASKED', reserved_usd = :reserved, sent_at = :at, note = NULL
                 WHERE id = :id AND status = 'WAITING'
                """)
            .param("id", id)
            .param("reserved", reservedUsd)
            .param("at", utc(at))
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public void sent(long id, String providerId) {
    jdbc.sql("UPDATE past_day_ai SET provider_id = :provider WHERE id = :id")
        .param("id", id)
        .param("provider", providerId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void note(long id, String note) {
    jdbc.sql("UPDATE past_day_ai SET note = :note WHERE id = :id AND status = 'WAITING'")
        .param("id", id)
        .param("note", note)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean stop(long id) {
    return jdbc.sql(
                """
                UPDATE past_day_ai
                   SET status = 'STOPPED', note = 'Stopped by you.'
                 WHERE id = :id AND status IN ('WAITING', 'ASKED')
                """)
            .param("id", id)
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public void end(
      long id,
      PastDayRun.Status status,
      BigDecimal costUsd,
      List<DayAnswer> answers,
      String note,
      Instant at) {
    jdbc.sql(
            """
            UPDATE past_day_ai
               SET status = CASE WHEN status = 'STOPPED' THEN status ELSE :status END,
                   note = CASE WHEN status = 'STOPPED' THEN note ELSE :note END,
                   cost_usd = coalesce(CAST(:cost AS NUMERIC), reserved_usd, 0),
                   answers = CAST(:answers AS JSONB), ended_at = :at
             WHERE id = :id AND ended_at IS NULL
            """)
        .param("id", id)
        .param("status", status.name())
        .param("note", note)
        .param("cost", costUsd)
        .param("answers", json.writeValueAsString(answers))
        .param("at", utc(at))
        .update();
  }

  private PastDayRun run(ResultSet rs) throws SQLException {
    String answers = rs.getString("answers");
    OffsetDateTime sent = rs.getObject("sent_at", OffsetDateTime.class);
    return new PastDayRun(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        rs.getString("market"),
        rs.getObject("day", LocalDate.class),
        rs.getInt("every_minutes"),
        rs.getInt("questions"),
        PastDayRun.Status.valueOf(rs.getString("status")),
        rs.getString("model"),
        rs.getString("version"),
        rs.getString("provider_id"),
        rs.getBigDecimal("expected_usd"),
        rs.getBigDecimal("cost_usd"),
        sent == null ? null : sent.toInstant(),
        rs.getString("note"),
        answers == null
            ? List.of()
            : json.readValue(answers, new TypeReference<List<DayAnswer>>() {}));
  }

  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
