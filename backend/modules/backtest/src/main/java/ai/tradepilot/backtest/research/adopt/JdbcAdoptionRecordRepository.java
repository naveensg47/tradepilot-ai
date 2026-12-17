package ai.tradepilot.backtest.research.adopt;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@link AdoptionRecordRepository} over {@code strategy_adoption_record} (Flyway V45). Inserts and
 * reads only; a database trigger refuses any update or delete.
 */
@Repository
public class JdbcAdoptionRecordRepository implements AdoptionRecordRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc database access
   */
  public JdbcAdoptionRecordRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public AdoptionRecord append(UUID userId, AdoptionRecord r) {
    long id =
        jdbc.sql(
                """
                INSERT INTO strategy_adoption_record (user_id, action, actor,
                    adopted_strategy_id, symbol, style, search_id, candidate_id, playbook_id,
                    rules_version, reason, recorded_at)
                VALUES (:user, :action, :actor, :adopted, :symbol, :style, :search, :candidate,
                    :playbook, :rules, :reason, :at)
                RETURNING id
                """)
            .param("user", userId)
            .param("action", r.action())
            .param("actor", r.actor().name())
            .param("adopted", r.adoptedStrategyId())
            .param("symbol", r.symbol())
            .param("style", r.style())
            .param("search", r.searchId())
            .param("candidate", r.candidateId())
            .param("playbook", r.playbookId())
            .param("rules", r.rulesVersion())
            .param("reason", r.reason())
            .param("at", r.recordedAt().atOffset(ZoneOffset.UTC))
            .query(Long.class)
            .single();
    return new AdoptionRecord(
        id,
        r.action(),
        r.actor(),
        r.adoptedStrategyId(),
        r.symbol(),
        r.style(),
        r.searchId(),
        r.candidateId(),
        r.playbookId(),
        r.rulesVersion(),
        r.reason(),
        r.recordedAt());
  }

  /** {@inheritDoc} */
  @Override
  public List<AdoptionRecord> newest(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT id, action, actor, adopted_strategy_id, symbol, style, search_id,"
                + " candidate_id, playbook_id, rules_version, reason, recorded_at"
                + " FROM strategy_adoption_record WHERE user_id = :user"
                + " ORDER BY recorded_at DESC, id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, n) ->
            new AdoptionRecord(
                rs.getLong("id"),
                rs.getString("action"),
                AdoptionActor.valueOf(rs.getString("actor")),
                rs.getLong("adopted_strategy_id"),
                rs.getString("symbol"),
                rs.getString("style"),
                rs.getObject("search_id", Long.class),
                rs.getString("candidate_id"),
                rs.getString("playbook_id"),
                rs.getString("rules_version"),
                rs.getString("reason"),
                rs.getObject("recorded_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<AdoptionActor> adoptedBy(UUID userId, long adoptedStrategyId) {
    return jdbc.sql(
            """
            SELECT actor FROM strategy_adoption_record
            WHERE user_id = :user AND adopted_strategy_id = :adopted AND action = 'ADOPTED'
            ORDER BY id DESC
            LIMIT 1
            """)
        .param("user", userId)
        .param("adopted", adoptedStrategyId)
        .query(String.class)
        .optional()
        .map(AdoptionActor::valueOf);
  }
}
