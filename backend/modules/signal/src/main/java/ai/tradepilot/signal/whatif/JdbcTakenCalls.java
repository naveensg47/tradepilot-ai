package ai.tradepilot.signal.whatif;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads, never writes, tables {@code trade} and {@code ready_trade} (owned by execution) to tell a
 * traded call from one that was only predicted. A read model here keeps the signal module free of a
 * dependency on execution, the same way the alert feed reads the audit tables (ADR-0050).
 */
@Repository
public class JdbcTakenCalls implements TakenCalls {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTakenCalls(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Set<Long> decisionIdsSince(Instant since) {
    return new HashSet<>(
        jdbc.sql(
                """
                SELECT decision_id FROM trade WHERE created_at >= :since
                UNION
                SELECT source_decision_id FROM ready_trade
                WHERE status = 'FIRED' AND created_at >= :since
                """)
            .param("since", since.atOffset(ZoneOffset.UTC))
            .query(Long.class)
            .list());
  }
}
