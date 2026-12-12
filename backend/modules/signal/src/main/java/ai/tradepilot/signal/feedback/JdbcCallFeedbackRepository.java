package ai.tradepilot.signal.feedback;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link CallFeedbackRepository} on table {@code call_feedback}. Why
 * the table exists is documented on {@link CallFeedback}. Reads join the market read and its signal
 * so each row says what the feedback is about.
 */
@Repository
public class JdbcCallFeedbackRepository implements CallFeedbackRepository {

  private static final String SELECT =
      """
      SELECT f.analysis_run_id, r.symbol, r.decided_at, r.outcome, s.direction, s.setup_type,
             f.verdict, f.note, f.created_at, f.updated_at
        FROM call_feedback f
        JOIN analysis_run r ON r.id = f.analysis_run_id
        LEFT JOIN signal s ON s.analysis_run_id = r.id
      """;

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcCallFeedbackRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public CallFeedback save(long decisionId, Verdict verdict, String note, Instant at) {
    jdbc.sql(
            """
            INSERT INTO call_feedback (analysis_run_id, verdict, note, created_at, updated_at)
            VALUES (:id, :verdict, :note, :at, :at)
            ON CONFLICT (analysis_run_id) DO UPDATE SET verdict = EXCLUDED.verdict,
                note = EXCLUDED.note, updated_at = EXCLUDED.updated_at
            """)
        .param("id", decisionId)
        .param("verdict", verdict.name())
        .param("note", note)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
    return find(decisionId)
        .orElseThrow(() -> new IllegalStateException("feedback on read " + decisionId));
  }

  /** {@inheritDoc} */
  @Override
  public boolean delete(long decisionId) {
    return jdbc.sql("DELETE FROM call_feedback WHERE analysis_run_id = :id")
            .param("id", decisionId)
            .update()
        > 0;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<CallFeedback> find(long decisionId) {
    return jdbc.sql(SELECT + " WHERE f.analysis_run_id = :id")
        .param("id", decisionId)
        .query(JdbcCallFeedbackRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<CallFeedback> changedBetween(Instant since, Instant until, String symbol) {
    return jdbc.sql(
            SELECT
                + """
                 WHERE f.updated_at >= :since AND f.updated_at < :until
                   AND (CAST(:symbol AS TEXT) IS NULL OR r.symbol = :symbol)
                 ORDER BY f.updated_at DESC
                """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .param("until", until.atOffset(ZoneOffset.UTC))
        .param("symbol", symbol)
        .query(JdbcCallFeedbackRepository::map)
        .list();
  }

  /** Maps one row. */
  private static CallFeedback map(ResultSet rs, int rowNum) throws SQLException {
    return new CallFeedback(
        rs.getLong("analysis_run_id"),
        rs.getString("symbol"),
        instant(rs, "decided_at"),
        rs.getString("outcome"),
        rs.getString("direction"),
        rs.getString("setup_type"),
        Verdict.valueOf(rs.getString("verdict")),
        rs.getString("note"),
        instant(rs, "created_at"),
        instant(rs, "updated_at"));
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}
