package ai.tradepilot.execution.trade;

import ai.tradepilot.risk.discipline.UnresolvedEntries;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@link UnresolvedEntries} over table {@code trade} (IR-13): the owner's trades still {@code
 * PLACING} (stored, answer not back yet) or {@code UNCONFIRMED} (the answer was lost). Either may
 * already be on the exchange, or arrive there after the kill switch looked; reconciliation settles
 * them later.
 */
@Repository
public class JdbcUnresolvedEntries implements UnresolvedEntries {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcUnresolvedEntries(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<String> describe(UUID userId) {
    return jdbc.sql(
            """
            SELECT symbol, direction, contracts, client_order_id FROM trade
             WHERE user_id = :user AND status IN ('PLACING', 'UNCONFIRMED')
             ORDER BY created_at, id
            """)
        .param("user", userId)
        .query((rs, n) ->
            "%s %s %d contracts (%s)"
                .formatted(
                    rs.getString("symbol"),
                    "LONG".equals(rs.getString("direction")) ? "buy" : "sell",
                    rs.getLong("contracts"),
                    rs.getString("client_order_id")))
        .list();
  }
}
