package ai.tradepilot.tracker.slow;

import ai.tradepilot.common.domain.Direction;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link SlowTradeRepository} (Flyway V71). Why the tables exist is
 * documented on {@link SlowTrade} and {@link SlowTradeCheckpoint}; the one-row table {@code
 * slow_trade_switch} keeps the trader's on/off choice across restarts.
 */
@Repository
public class JdbcSlowTradeRepository implements SlowTradeRepository {

  private static final String SELECT = "SELECT * FROM slow_trade ";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcSlowTradeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Boolean> findEnabled() {
    return jdbc.sql("SELECT enabled FROM slow_trade_switch WHERE id = 1")
        .query(Boolean.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void saveEnabled(boolean enabled, Instant at) {
    jdbc.sql(
            """
            INSERT INTO slow_trade_switch (id, enabled, changed_at) VALUES (1, :enabled, :at)
            ON CONFLICT (id) DO UPDATE SET enabled = EXCLUDED.enabled,
                changed_at = EXCLUDED.changed_at
            """)
        .param("enabled", enabled)
        .param("at", utc(at))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<SlowTradeCheckpoint> findCheckpoints() {
    return jdbc.sql("SELECT symbol, open_time, price FROM slow_trade_checkpoint ORDER BY symbol")
        .query((rs, n) ->
            new SlowTradeCheckpoint(
                rs.getString("symbol"), instant(rs, "open_time"), rs.getBigDecimal("price")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void saveCheckpoint(SlowTradeCheckpoint checkpoint) {
    jdbc.sql(
            """
            INSERT INTO slow_trade_checkpoint (symbol, open_time, price)
            VALUES (:symbol, :openTime, :price)
            ON CONFLICT (symbol) DO UPDATE SET open_time = EXCLUDED.open_time,
                price = EXCLUDED.price
            """)
        .param("symbol", checkpoint.symbol())
        .param("openTime", utc(checkpoint.openTime()))
        .param("price", checkpoint.price())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<SlowTrade> findNewest(String symbol) {
    return jdbc.sql(SELECT + "WHERE symbol = :symbol ORDER BY opened_at DESC LIMIT 1")
        .param("symbol", symbol)
        .query(JdbcSlowTradeRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<SlowTrade> findAll() {
    return jdbc.sql(SELECT + "ORDER BY opened_at DESC, id DESC")
        .query(JdbcSlowTradeRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public SlowTrade save(SlowTrade trade) {
    if (trade.id() == null) {
      return jdbc.sql(
              """
              INSERT INTO slow_trade (symbol, direction, opened_at, entry_price, stop_price,
                  target_price, day_range, status)
              VALUES (:symbol, :direction, :openedAt, :entry, :stop, :target, :range, :status)
              RETURNING *
              """)
          .param("symbol", trade.symbol())
          .param("direction", trade.direction().name())
          .param("openedAt", utc(trade.openedAt()))
          .param("entry", trade.entry())
          .param("stop", trade.stop())
          .param("target", trade.target())
          .param("range", trade.dayRange())
          .param("status", trade.status().name())
          .query(JdbcSlowTradeRepository::map)
          .single();
    }
    return jdbc.sql(
            """
            UPDATE slow_trade SET status = :status, closed_at = :closedAt, exit_price = :exit,
                cost_points = :cost, result_r = :result
            WHERE id = :id RETURNING *
            """)
        .param("id", trade.id())
        .param("status", trade.status().name())
        .param("closedAt", trade.closedAt() == null ? null : utc(trade.closedAt()))
        .param("exit", trade.exitPrice())
        .param("cost", trade.costPoints())
        .param("result", trade.resultR())
        .query(JdbcSlowTradeRepository::map)
        .single();
  }

  /** Reads one trade. */
  private static SlowTrade map(ResultSet rs, int row) throws SQLException {
    return new SlowTrade(
        rs.getLong("id"),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        instant(rs, "opened_at"),
        rs.getBigDecimal("entry_price"),
        rs.getBigDecimal("stop_price"),
        rs.getBigDecimal("target_price"),
        rs.getBigDecimal("day_range"),
        SlowTradeStatus.valueOf(rs.getString("status")),
        instant(rs, "closed_at"),
        rs.getBigDecimal("exit_price"),
        rs.getBigDecimal("cost_points"),
        rs.getBigDecimal("result_r"));
  }

  /** Reads a time that may be null. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }

  /** A time as PostgreSQL's driver takes it. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
