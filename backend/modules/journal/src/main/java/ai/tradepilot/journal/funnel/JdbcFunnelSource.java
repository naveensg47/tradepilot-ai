package ai.tradepilot.journal.funnel;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.journal.funnel.OpportunityFunnel.Count;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link FunnelSource}. Reads {@code analysis_run}, {@code
 * ready_trade}, {@code pre_trade_check} and {@code trade} with plain SQL and writes nothing.
 */
@Repository
public class JdbcFunnelSource implements FunnelSource {

  /** Detail the no-chase rule stores on an idea it drops (ADR-0061, ReadyTradeBook). */
  static final String CHASE_DETAIL = "%not chasing%";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcFunnelSource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Map<String, Integer> countBySymbol(
      FunnelStep step, UUID userId, ExchangeVenue venue, Instant since) {
    String sql =
        switch (step) {
          case READS ->
              "SELECT symbol, count(*) AS n FROM analysis_run a WHERE a.ai_model IS NOT NULL"
                  + " AND a.decided_at >= :since AND NOT EXISTS (SELECT 1 FROM ready_trade r"
                  + " WHERE r.fired_decision_id = a.id) GROUP BY symbol";
          case IDEAS ->
              "SELECT symbol, count(*) AS n FROM ready_trade WHERE created_at >= :since"
                  + " AND re_entry_of_trade IS NULL GROUP BY symbol";
          case TRIGGERED ->
              "SELECT symbol, count(*) AS n FROM ready_trade WHERE created_at >= :since"
                  + " AND re_entry_of_trade IS NULL AND status = 'FIRED' GROUP BY symbol";
          case SIGNALS ->
              "SELECT symbol, count(*) AS n FROM analysis_run WHERE decided_at >= :since"
                  + " AND outcome = 'SIGNAL' GROUP BY symbol";
          case ALLOWED ->
              "SELECT a.symbol, count(*) AS n FROM pre_trade_check c"
                  + " JOIN analysis_run a ON a.id = c.decision_id WHERE c.user_id = :user"
                  + " AND c.checked_at >= :since AND c.allowed GROUP BY a.symbol";
          case SENT ->
              "SELECT symbol, count(*) AS n FROM trade WHERE user_id = :user AND venue = :venue"
                  + " AND created_at >= :since AND status <> 'REJECTED' GROUP BY symbol";
          case FILLED ->
              "SELECT symbol, count(*) AS n FROM trade WHERE user_id = :user AND venue = :venue"
                  + " AND created_at >= :since AND opened_at IS NOT NULL AND filled_contracts > 0"
                  + " GROUP BY symbol";
          case WON ->
              "SELECT symbol, count(*) AS n FROM trade WHERE user_id = :user AND venue = :venue"
                  + " AND created_at >= :since AND status = 'CLOSED' AND pnl > 0 GROUP BY symbol";
        };
    Map<String, Integer> counts = new LinkedHashMap<>();
    var statement = jdbc.sql(sql).param("since", at(since));
    if (sql.contains(":user")) {
      statement = statement.param("user", userId);
    }
    if (sql.contains(":venue")) {
      statement = statement.param("venue", venue.name());
    }
    statement.query((rs, n) -> counts.put(rs.getString("symbol"), rs.getInt("n"))).list();
    return counts;
  }

  /** {@inheritDoc} */
  @Override
  public List<Count> ideaEnds(Instant since) {
    return jdbc.sql(
            """
            SELECT CASE WHEN status = 'EXPIRED' AND closed_detail LIKE :chase THEN 'CHASED'
                        ELSE status END AS k, count(*) AS n
              FROM ready_trade WHERE created_at >= :since AND re_entry_of_trade IS NULL
             GROUP BY 1 ORDER BY 2 DESC, 1
            """)
        .param("since", at(since))
        .param("chase", CHASE_DETAIL)
        .query((rs, n) -> new Count(rs.getString("k"), rs.getInt("n")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<Count> firedButSkipped(Instant since) {
    return jdbc.sql(
            """
            SELECT a.skip_reason AS k, count(*) AS n
              FROM ready_trade r JOIN analysis_run a ON a.id = r.fired_decision_id
             WHERE r.created_at >= :since AND a.outcome = 'SKIPPED'
             GROUP BY 1 ORDER BY 2 DESC, 1
            """)
        .param("since", at(since))
        .query((rs, n) -> new Count(rs.getString("k"), rs.getInt("n")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<Count> readSkips(Instant since, int limit) {
    return jdbc.sql(
            """
            SELECT a.skip_reason AS k, count(*) AS n FROM analysis_run a
             WHERE a.decided_at >= :since AND a.outcome = 'SKIPPED'
               AND NOT EXISTS (SELECT 1 FROM ready_trade r WHERE r.fired_decision_id = a.id)
             GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT :limit
            """)
        .param("since", at(since))
        .param("limit", limit)
        .query((rs, n) -> new Count(rs.getString("k"), rs.getInt("n")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<Count> vetoes(UUID userId, Instant since, int limit) {
    return jdbc.sql(
            """
            SELECT v->>'code' AS k, count(*) AS n
              FROM pre_trade_check c, jsonb_array_elements(c.vetoes) v
             WHERE c.user_id = :user AND c.checked_at >= :since
             GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT :limit
            """)
        .param("user", userId)
        .param("since", at(since))
        .param("limit", limit)
        .query((rs, n) -> new Count(rs.getString("k"), rs.getInt("n")))
        .list();
  }

  /** The period start for the driver. */
  private static OffsetDateTime at(Instant since) {
    return since.atOffset(ZoneOffset.UTC);
  }
}
