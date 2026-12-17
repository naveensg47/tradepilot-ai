package ai.tradepilot.journal.learning;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link LearningProposalRepository} on table {@code
 * learning_proposal} (Flyway V46). Why the table exists is on {@link LearningProposal}.
 */
@Repository
public class JdbcLearningProposalRepository implements LearningProposalRepository {

  private static final String COLUMNS =
      "id, proposal_key, version, title, change_text, reason, evidence_symbol, evidence_day,"
          + " evidence_as_of, evidence_plan_ids, status, created_at, decided_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcLearningProposalRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public LearningProposal insert(UUID userId, LearningProposal p) {
    LearningProposal.Evidence e = p.evidence();
    long id =
        jdbc.sql(
                "INSERT INTO learning_proposal (user_id, proposal_key, version, title, change_text,"
                    + " reason, evidence_symbol, evidence_day, evidence_as_of, evidence_plan_ids,"
                    + " status, created_at) VALUES (:user, :key, :version, :title, :change,"
                    + " :reason, :symbol, :day, :asOf, :plans, :status, :at) RETURNING id")
            .param("user", userId)
            .param("key", p.key())
            .param("version", p.version())
            .param("title", p.title())
            .param("change", p.change())
            .param("reason", p.reason())
            .param("symbol", e.symbol())
            .param("day", e.day())
            .param("asOf", e.asOf() == null ? null : e.asOf().atOffset(ZoneOffset.UTC))
            .param("plans", e.planIds().toArray(Long[]::new))
            .param("status", p.status().name())
            .param("at", p.createdAt().atOffset(ZoneOffset.UTC))
            .query(Long.class)
            .single();
    return new LearningProposal(
        id,
        p.key(),
        p.version(),
        p.title(),
        p.change(),
        p.reason(),
        e,
        p.status(),
        p.createdAt(),
        null);
  }

  /** {@inheritDoc} */
  @Override
  public void setStatus(UUID userId, long id, ProposalStatus status, Instant at) {
    jdbc.sql(
            "UPDATE learning_proposal SET status = :status, decided_at = :at"
                + " WHERE id = :id AND user_id = :user")
        .param("status", status.name())
        .param("at", at.atOffset(ZoneOffset.UTC))
        .param("id", id)
        .param("user", userId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<LearningProposal> versions(UUID userId, UUID key) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM learning_proposal WHERE user_id = :user AND proposal_key = :key"
                + " ORDER BY version")
        .param("user", userId)
        .param("key", key)
        .query(JdbcLearningProposalRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<LearningProposal> latest(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM (SELECT DISTINCT ON (proposal_key) * FROM learning_proposal"
                + " WHERE user_id = :user ORDER BY proposal_key, version DESC) p"
                + " ORDER BY created_at DESC, id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query(JdbcLearningProposalRepository::map)
        .list();
  }

  /** Maps one row. */
  private static LearningProposal map(ResultSet rs, int row) throws SQLException {
    Array plans = rs.getArray("evidence_plan_ids");
    List<Long> planIds = new ArrayList<>();
    if (plans != null) {
      for (Object o : (Object[]) plans.getArray()) {
        planIds.add(((Number) o).longValue());
      }
    }
    LocalDate day = rs.getObject("evidence_day", LocalDate.class);
    return new LearningProposal(
        rs.getLong("id"),
        rs.getObject("proposal_key", UUID.class),
        rs.getInt("version"),
        rs.getString("title"),
        rs.getString("change_text"),
        rs.getString("reason"),
        new LearningProposal.Evidence(
            rs.getString("evidence_symbol"), day, instant(rs, "evidence_as_of"), planIds),
        ProposalStatus.valueOf(rs.getString("status")),
        instant(rs, "created_at"),
        instant(rs, "decided_at"));
  }

  /** A nullable timestamp column as an instant. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }
}
