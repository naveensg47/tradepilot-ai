package ai.tradepilot.journal.execution;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link ExecutionSource}. Reads {@code trade}, {@code analysis_run}
 * and {@code ready_trade} (tables owned by other modules) with plain SQL and writes nothing, so the
 * report cannot change how the autopilot trades.
 */
@Repository
public class JdbcExecutionSource implements ExecutionSource {

  /** The far past, so "all time" is the same query as a period. */
  private static final OffsetDateTime BEGINNING = Instant.EPOCH.atOffset(ZoneOffset.UTC);

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcExecutionSource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<ExecutionTrade> trades(UUID userId, ExchangeVenue venue, Instant since) {
    return jdbc.sql(
            """
            SELECT t.id, t.symbol, t.direction, t.status, a.decided_at, t.created_at, t.opened_at,
                   t.planned_entry, t.entry_price, t.stop_price, t.filled_contracts, t.fees,
                   t.risk_amount, t.note,
                   EXISTS (SELECT 1 FROM ready_trade r WHERE r.fired_decision_id = t.decision_id)
                     AS from_ready
              FROM trade t JOIN analysis_run a ON a.id = t.decision_id
             WHERE t.user_id = :user AND t.venue = :venue AND t.created_at >= :since
             ORDER BY t.created_at, t.id
            """)
        .param("user", userId)
        .param("venue", venue.name())
        .param("since", since == null ? BEGINNING : since.atOffset(ZoneOffset.UTC))
        .query(JdbcExecutionSource::mapRow)
        .list();
  }

  /** {@inheritDoc} Reads {@code trading_account}; an account without a row is in paper mode. */
  @Override
  public String mode(UUID userId) {
    return jdbc.sql("SELECT mode FROM trading_account WHERE user_id = :user")
        .param("user", userId)
        .query(String.class)
        .optional()
        .orElse(ExecutionQualityCalculator.PAPER);
  }

  /** {@inheritDoc} */
  @Override
  public int filledFromEarlier(UUID userId, ExchangeVenue venue, Instant since) {
    if (since == null) {
      return 0;
    }
    OffsetDateTime start = since.atOffset(ZoneOffset.UTC);
    return jdbc.sql(
            "SELECT count(*) FROM trade WHERE user_id = :user AND venue = :venue"
                + " AND created_at < :since AND opened_at >= :since")
        .param("user", userId)
        .param("venue", venue.name())
        .param("since", start)
        .query(Integer.class)
        .single();
  }

  /** Maps one joined row. */
  private static ExecutionTrade mapRow(ResultSet rs, int rowNum) throws SQLException {
    return new ExecutionTrade(
        rs.getLong("id"),
        rs.getString("symbol"),
        rs.getString("direction"),
        rs.getString("status"),
        rs.getBoolean("from_ready"),
        instant(rs, "decided_at"),
        instant(rs, "created_at"),
        instant(rs, "opened_at"),
        rs.getBigDecimal("planned_entry"),
        rs.getBigDecimal("entry_price"),
        rs.getBigDecimal("stop_price"),
        rs.getLong("filled_contracts"),
        rs.getBigDecimal("fees"),
        rs.getBigDecimal("risk_amount"),
        rs.getString("note"));
  }

  /** Reads a nullable timestamp. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
    return t == null ? null : t.toInstant();
  }
}
