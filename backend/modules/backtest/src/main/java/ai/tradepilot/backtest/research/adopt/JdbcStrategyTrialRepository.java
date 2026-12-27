package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.common.strategy.AdoptedStrategy;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link StrategyTrialRepository} over the {@code strategy_trial} table. */
@Repository
public class JdbcStrategyTrialRepository implements StrategyTrialRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc database access
   */
  public JdbcStrategyTrialRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public boolean tradedBefore(UUID userId, AdoptedStrategy strategy) {
    return jdbc.sql(
            """
            SELECT EXISTS (
              SELECT 1 FROM adopted_strategy a
              LEFT JOIN strategy_trial t ON t.adopted_strategy_id = a.id
              WHERE a.user_id = :user AND a.symbol = :symbol AND a.style = :style
                AND a.candidate_id = :candidate
                AND a.playbook_id IS NOT DISTINCT FROM CAST(:playbook AS TEXT)
                AND a.id <> :id
                AND (t.adopted_strategy_id IS NULL OR t.ended_at IS NOT NULL))
            """)
        .param("user", userId)
        .param("symbol", strategy.symbol())
        .param("style", strategy.style().name())
        .param("candidate", strategy.candidateId())
        .param("playbook", strategy.playbookId())
        .param("id", strategy.id())
        .query(Boolean.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public void start(long adoptedStrategyId, Instant startedAt, Instant endsAt) {
    jdbc.sql(
            "INSERT INTO strategy_trial (adopted_strategy_id, started_at, ends_at)"
                + " VALUES (:id, :started, :ends)")
        .param("id", adoptedStrategyId)
        .param("started", utc(startedAt))
        .param("ends", utc(endsAt))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<StrategyTrial> running(UUID userId) {
    return jdbc.sql(
            """
            SELECT t.adopted_strategy_id, t.started_at, t.ends_at, t.open_trades, t.closed_trades,
                   t.wins, t.total_r
            FROM strategy_trial t
            JOIN adopted_strategy a ON a.id = t.adopted_strategy_id
            WHERE a.user_id = :user AND a.retired_at IS NULL AND t.ended_at IS NULL
            ORDER BY t.adopted_strategy_id
            """)
        .param("user", userId)
        .query((rs, row) ->
            new StrategyTrial(
                rs.getLong("adopted_strategy_id"),
                rs.getObject("started_at", OffsetDateTime.class).toInstant(),
                rs.getObject("ends_at", OffsetDateTime.class).toInstant(),
                new StrategyTrial.Practice(
                    rs.getInt("open_trades"),
                    rs.getInt("closed_trades"),
                    rs.getInt("wins"),
                    rs.getDouble("total_r"))))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public boolean onTrial(long adoptedStrategyId) {
    return jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM strategy_trial WHERE adopted_strategy_id = :id"
                + " AND ended_at IS NULL)")
        .param("id", adoptedStrategyId)
        .query(Boolean.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public void record(long adoptedStrategyId, StrategyTrial.Practice practice, Instant at) {
    jdbc.sql(
            "UPDATE strategy_trial SET open_trades = :open, closed_trades = :closed, wins = :wins,"
                + " total_r = :total, checked_at = :at"
                + " WHERE adopted_strategy_id = :id AND ended_at IS NULL")
        .param("open", practice.open())
        .param("closed", practice.closed())
        .param("wins", practice.wins())
        .param("total", practice.totalR())
        .param("at", utc(at))
        .param("id", adoptedStrategyId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public int finish(
      Collection<Long> adoptedStrategyIds, StrategyTrial.Outcome outcome, Instant at) {
    if (adoptedStrategyIds.isEmpty()) {
      return 0;
    }
    return jdbc.sql(
            "UPDATE strategy_trial SET ended_at = :at, outcome = :outcome"
                + " WHERE adopted_strategy_id IN (:ids) AND ended_at IS NULL")
        .param("at", utc(at))
        .param("outcome", outcome.name())
        .param("ids", List.copyOf(adoptedStrategyIds))
        .update();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
