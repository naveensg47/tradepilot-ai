package ai.tradepilot.signal.adopted;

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
            "SELECT EXISTS (SELECT 1 FROM trade t WHERE t.symbol = :symbol AND " + LIVE + ")")
        .param("symbol", symbol)
        .query(Boolean.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public List<Result> results(Collection<Long> adoptedStrategyIds) {
    if (adoptedStrategyIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT s.adopted_strategy_id,
              count(*) FILTER (WHERE %s) AS open,
              count(*) FILTER (WHERE t.status = 'CLOSED') AS closed,
              count(*) FILTER (WHERE t.status = 'CLOSED' AND t.pnl > 0) AS wins,
              COALESCE(sum(t.pnl) FILTER (WHERE t.status = 'CLOSED'), 0) AS pnl
            FROM trade t JOIN signal s ON s.analysis_run_id = t.decision_id
            WHERE s.adopted_strategy_id IN (:ids)
            GROUP BY s.adopted_strategy_id
            ORDER BY s.adopted_strategy_id
            """
                .formatted(LIVE))
        .param("ids", List.copyOf(adoptedStrategyIds))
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
