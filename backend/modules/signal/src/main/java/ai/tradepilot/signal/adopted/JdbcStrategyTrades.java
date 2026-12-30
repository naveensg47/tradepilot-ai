package ai.tradepilot.signal.adopted;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link StrategyTrades} over the {@code trade} and {@code signal} tables. */
@Repository
public class JdbcStrategyTrades implements StrategyTrades {

  /** Trades that hold, or are about to hold, a position. */
  private static final String LIVE =
      "t.status IN ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN')";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcStrategyTrades(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public boolean marketTaken(String symbol) {
    return jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM trade t WHERE t.symbol = :symbol AND "
                + LIVE
                + " AND NOT EXISTS (SELECT 1 FROM signal s WHERE s.analysis_run_id = t.decision_id"
                + " AND s.setup_type = :trial))")
        .param("symbol", symbol)
        .param("trial", SetupType.RANGE_TRIAL.name())
        .query(Boolean.class)
        .single();
  }

  /** {@inheritDoc} Trades of earlier adoptions of the same rules count too. */
  @Override
  public List<Result> results(Collection<Long> adoptedStrategyIds, ExchangeVenue venue) {
    if (adoptedStrategyIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT mine.id AS adopted_strategy_id,
              count(*) FILTER (WHERE %s) AS open,
              count(*) FILTER (WHERE t.status = 'CLOSED') AS closed,
              count(*) FILTER (WHERE t.status = 'CLOSED' AND t.pnl > 0) AS wins,
              COALESCE(sum(t.pnl) FILTER (WHERE t.status = 'CLOSED'), 0) AS pnl
            FROM adopted_strategy mine
            JOIN adopted_strategy same ON same.user_id = mine.user_id
              AND same.symbol = mine.symbol AND same.style = mine.style
              AND same.candidate_id = mine.candidate_id
              AND same.playbook_id IS NOT DISTINCT FROM mine.playbook_id
              AND same.regime IS NOT DISTINCT FROM mine.regime
            JOIN signal s ON s.adopted_strategy_id = same.id
            JOIN trade t ON t.decision_id = s.analysis_run_id AND t.venue = :venue
              AND t.user_id = mine.user_id
            WHERE mine.id IN (:ids)
            GROUP BY mine.id
            ORDER BY mine.id
            """
                .formatted(LIVE))
        .param("ids", List.copyOf(adoptedStrategyIds))
        .param("venue", venue.name())
        .query((rs, row) ->
            new Result(
                rs.getLong("adopted_strategy_id"),
                rs.getInt("open"),
                rs.getInt("closed"),
                rs.getInt("wins"),
                rs.getBigDecimal("pnl")))
        .list();
  }
}
