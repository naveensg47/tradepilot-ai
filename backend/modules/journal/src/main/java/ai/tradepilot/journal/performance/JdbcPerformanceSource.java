package ai.tradepilot.journal.performance;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link PerformanceSource}. Reads tables owned by other modules
 * ({@code trade}, {@code trade_event}, {@code pre_trade_check}, {@code discipline_event}) the same
 * way the alert feed does: plain SQL, no write, so the report cannot change trading behaviour.
 */
@Repository
public class JdbcPerformanceSource implements PerformanceSource {

  /** The far past, so "all time" is the same query as a period. */
  private static final OffsetDateTime BEGINNING = Instant.EPOCH.atOffset(ZoneOffset.UTC);

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcPerformanceSource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<ClosedTrade> closedTrades(UUID userId, ExchangeVenue venue, Instant since) {
    return jdbc.sql(
            // The market kind comes from the read that decided the trade (ADR-0055 am. 1). A
            // LEFT JOIN, so a trade is never dropped from the report for lack of one.
            "SELECT t.id, t.symbol, t.direction, t.opened_at, t.closed_at, t.pnl, t.fees,"
                + " t.risk_amount, t.equity_at_entry, r.regime FROM trade t"
                + " LEFT JOIN analysis_run r ON r.id = t.decision_id"
                + " WHERE t.user_id = :user AND t.venue = :venue AND t.status = 'CLOSED'"
                + " AND t.pnl IS NOT NULL"
                + " AND t.opened_at IS NOT NULL AND t.closed_at >= :since"
                + " ORDER BY t.closed_at, t.id")
        .param("user", userId)
        .param("venue", venue.name())
        .param("since", from(since))
        .query(JdbcPerformanceSource::mapRow)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public DisciplineRecord discipline(UUID userId, ExchangeVenue venue, Instant since) {
    OffsetDateTime start = from(since);
    int blocked =
        count(
            "SELECT count(*) FROM pre_trade_check"
                + " WHERE user_id = :user AND NOT allowed AND checked_at >= :since",
            userId,
            start);
    int bypassed =
        countOn(
            venue,
            "SELECT count(*) FROM trade t JOIN pre_trade_check c ON c.id = t.pre_trade_check_id"
                + " WHERE t.user_id = :user AND t.venue = :venue AND NOT c.allowed"
                + " AND t.created_at >= :since",
            userId,
            start);
    int stops =
        count(
            "SELECT count(*) FROM discipline_event WHERE user_id = :user"
                + " AND event_type = 'STATE_CHANGED'"
                + " AND reason IN ('KILLED', 'LOCKED_FOR_DAY', 'COOLDOWN') AND occurred_at >= :since",
            userId,
            start);
    int mismatches =
        countOn(
            venue,
            "SELECT count(*) FROM trade_event e JOIN trade t ON t.id = e.trade_id"
                + " WHERE t.user_id = :user AND t.venue = :venue AND e.event_type = 'MISMATCH'"
                + " AND e.at >= :since",
            userId,
            start);
    return new DisciplineRecord(blocked, bypassed, stops, mismatches);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> firstTradeOpenedAt(UUID userId, ExchangeVenue venue) {
    return jdbc.sql("SELECT min(opened_at) FROM trade WHERE user_id = :user AND venue = :venue")
        .param("user", userId)
        .param("venue", venue.name())
        .query((rs, n) -> rs.getObject(1, OffsetDateTime.class))
        .optional()
        .map(OffsetDateTime::toInstant);
  }

  /** {@inheritDoc} Reads {@code trading_account}; an account without a row is in paper mode. */
  @Override
  public String mode(UUID userId) {
    return jdbc.sql("SELECT mode FROM trading_account WHERE user_id = :user")
        .param("user", userId)
        .query(String.class)
        .optional()
        .orElse("PAPER");
  }

  /** Runs a count query for one account and period. */
  private int count(String sql, UUID userId, OffsetDateTime since) {
    return jdbc.sql(sql).param("user", userId).param("since", since).query(Integer.class).single();
  }

  /** Runs a count query over the trades of one Delta account. */
  private int countOn(ExchangeVenue venue, String sql, UUID userId, OffsetDateTime since) {
    return jdbc.sql(sql)
        .param("user", userId)
        .param("venue", venue.name())
        .param("since", since)
        .query(Integer.class)
        .single();
  }

  /** Converts the period start for the driver; null means all time. */
  private static OffsetDateTime from(Instant since) {
    return since == null ? BEGINNING : since.atOffset(ZoneOffset.UTC);
  }

  /** Maps one trade row. */
  private static ClosedTrade mapRow(ResultSet rs, int rowNum) throws SQLException {
    // R10: unknown fees stay null (counted as unknown), never zero.
    BigDecimal fees = rs.getBigDecimal("fees");
    return new ClosedTrade(
        rs.getLong("id"),
        rs.getString("symbol"),
        rs.getString("direction"),
        rs.getObject("opened_at", OffsetDateTime.class).toInstant(),
        rs.getObject("closed_at", OffsetDateTime.class).toInstant(),
        rs.getBigDecimal("pnl"),
        fees,
        rs.getBigDecimal("risk_amount"),
        rs.getBigDecimal("equity_at_entry"),
        rs.getString("regime"));
  }
}
