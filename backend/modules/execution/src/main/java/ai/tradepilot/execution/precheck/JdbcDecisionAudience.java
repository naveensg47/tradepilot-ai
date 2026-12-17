package ai.tradepilot.execution.precheck;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads, never writes, tables {@code ready_trade} (owned by signal) and {@code trade} for {@link
 * DecisionAudience}: a decision fired from a re-entry belongs to the owner of the stopped trade.
 * The firer links the ready trade to its decision before publishing the signal, so the link is
 * there when the pre-trade check asks.
 */
@Repository
public class JdbcDecisionAudience implements DecisionAudience {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcDecisionAudience(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<UUID> onlyFor(long decisionId) {
    return jdbc.sql(
            """
            SELECT t.user_id FROM ready_trade r JOIN trade t ON t.id = r.re_entry_of_trade
             WHERE r.fired_decision_id = :decision
             LIMIT 1
            """)
        .param("decision", decisionId)
        .query(UUID.class)
        .optional();
  }
}
