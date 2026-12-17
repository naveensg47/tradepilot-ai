package ai.tradepilot.backtest.dayreplay;

import ai.tradepilot.common.domain.Direction;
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
 * Reads the day replay's facts from {@code ready_trade}, {@code trade} and {@code trade_event}.
 * Read only; the tables are documented where they are created.
 */
@Repository
public class JdbcDayReplaySource implements DayReplaySource {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcDayReplaySource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<DayPlan> plans(UUID userId, String symbol, Instant from, Instant to) {
    return jdbc.sql(
            """
            SELECT id, symbol, direction, setup_type, conviction, trigger_price, stop_price,
                   target1_price, target2_price, target3_price, atr, reason, created_at,
                   expires_at, status, closed_at, closed_detail,
                   re_entry_of_trade IS NOT NULL AS re_entry
              FROM ready_trade
             WHERE symbol = :symbol AND created_at < :to
               AND COALESCE(closed_at, expires_at) >= :from
               AND (re_entry_of_trade IS NULL
                    OR re_entry_of_trade IN (SELECT id FROM trade WHERE user_id = :user))
             ORDER BY created_at, id
            """)
        .param("user", userId)
        .param("symbol", symbol)
        .param("from", utc(from))
        .param("to", utc(to))
        .query(JdbcDayReplaySource::plan)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<DayTrade> trades(UUID userId, String symbol, Instant from, Instant to) {
    return jdbc.sql(
            """
            SELECT t.id, t.direction, t.status, t.planned_entry, t.entry_price, t.stop_price,
                   t.exit_price, t.pnl, t.exit_reason, t.created_at, t.opened_at, t.closed_at,
                   (SELECT r.id FROM ready_trade r WHERE r.fired_decision_id = t.decision_id
                     LIMIT 1) AS plan_id
              FROM trade t
             WHERE t.user_id = :user AND t.symbol = :symbol AND t.created_at < :to
               AND (t.closed_at IS NULL OR t.closed_at >= :from)
             ORDER BY t.created_at, t.id
            """)
        .param("user", userId)
        .param("symbol", symbol)
        .param("from", utc(from))
        .param("to", utc(to))
        .query((rs, n) ->
            new DayTrade(
                rs.getLong("id"),
                rs.getString("direction"),
                rs.getString("status"),
                rs.getBigDecimal("planned_entry"),
                rs.getBigDecimal("entry_price"),
                rs.getBigDecimal("stop_price"),
                rs.getBigDecimal("exit_price"),
                rs.getBigDecimal("pnl"),
                rs.getString("exit_reason"),
                instant(rs, "created_at"),
                instant(rs, "opened_at"),
                instant(rs, "closed_at"),
                rs.getObject("plan_id", Long.class)))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<DayTargetHit> targetHits(UUID userId, String symbol, Instant from, Instant to) {
    return jdbc.sql(
            """
            SELECT e.trade_id, e.at, e.detail
              FROM trade_event e JOIN trade t ON t.id = e.trade_id
             WHERE t.user_id = :user AND t.symbol = :symbol AND e.event_type = 'PARTIAL_EXIT'
               AND e.detail LIKE 'Target %reached at%' AND e.at >= :from AND e.at < :to
             ORDER BY e.at, e.id
            """)
        .param("user", userId)
        .param("symbol", symbol)
        .param("from", utc(from))
        .param("to", utc(to))
        .query((rs, n) ->
            new DayTargetHit(rs.getLong("trade_id"), instant(rs, "at"), rs.getString("detail")))
        .list();
  }

  /** Maps one ready_trade row. */
  private static DayPlan plan(ResultSet rs, int rowNum) throws SQLException {
    return new DayPlan(
        rs.getLong("id"),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        rs.getString("setup_type"),
        rs.getInt("conviction"),
        rs.getDouble("trigger_price"),
        rs.getDouble("stop_price"),
        rs.getDouble("target1_price"),
        rs.getDouble("target2_price"),
        rs.getDouble("target3_price"),
        rs.getDouble("atr"),
        rs.getString("reason"),
        instant(rs, "created_at"),
        instant(rs, "expires_at"),
        rs.getString("status"),
        instant(rs, "closed_at"),
        rs.getString("closed_detail"),
        rs.getBoolean("re_entry"));
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Converts an instant for TIMESTAMPTZ parameters. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
