package ai.tradepilot.execution.trade;

import ai.tradepilot.common.domain.Direction;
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
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL implementation of {@link TradeRepository} on tables {@code trade} and {@code
 * trade_event}. Why the tables exist is documented on {@link ManagedTrade} and {@link TradeEvent}.
 */
@Repository
public class JdbcTradeRepository implements TradeRepository {
  @Override
  @Transactional
  public void updateWithEvent(ManagedTrade trade, TradeEventType type, String detail, Instant at) {
    update(trade);
    appendEvent(trade.id(), type, detail, at);
  }

  private static final String LIVE =
      TradeStatus.LIVE.stream().map(s -> "'" + s.name() + "'").reduce((a, b) -> a + "," + b).get();

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ManagedTrade> insert(ManagedTrade t) {
    return jdbc.sql(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                + " status, client_order_id, contracts, planned_entry, stop_price,"
                + " take_profit_price, risk_pct, note, entry_expires_at, created_at, updated_at)"
                + " VALUES (:check, :decision, :user, :symbol, :direction, :status, :cid,"
                + " :contracts, :entry, :stop, :tp, :risk, :note, :expires, :created, :updated)"
                + " ON CONFLICT (pre_trade_check_id) DO NOTHING RETURNING id")
        .param("check", t.preTradeCheckId())
        .param("decision", t.decisionId())
        .param("user", t.userId())
        .param("symbol", t.symbol())
        .param("direction", t.direction().name())
        .param("status", t.status().name())
        .param("cid", t.clientOrderId())
        .param("contracts", t.contracts())
        .param("entry", t.plannedEntry())
        .param("stop", t.stopPrice())
        .param("tp", t.takeProfitPrice())
        .param("risk", t.riskPct())
        .param("note", t.note())
        .param("expires", utc(t.entryExpiresAt()))
        .param("created", utc(t.createdAt()))
        .param("updated", utc(t.updatedAt()))
        .query(Long.class)
        .optional()
        .map(t::withId);
  }

  /** {@inheritDoc} */
  @Override
  public void update(ManagedTrade t) {
    jdbc.sql(
            "UPDATE trade SET status = :status, exchange_order_id = :orderId,"
                + " contracts = :contracts, filled_contracts = :filled,"
                + " contract_value = :value, entry_price = :entryPrice, exit_price = :exitPrice,"
                + " fees = :fees, pnl = :pnl, risk_amount = :riskAmount,"
                + " equity_at_entry = :equity, exit_reason = :reason, note = :note,"
                + " opened_at = :opened, closed_at = :closed, updated_at = :updated"
                + " WHERE id = :id")
        .param("id", t.id())
        .param("status", t.status().name())
        .param("orderId", t.exchangeOrderId())
        .param("contracts", t.contracts())
        .param("filled", t.filledContracts())
        .param("value", t.contractValue())
        .param("entryPrice", t.entryPrice())
        .param("exitPrice", t.exitPrice())
        .param("fees", t.fees())
        .param("pnl", t.pnl())
        .param("riskAmount", t.riskAmount())
        .param("equity", t.equityAtEntry())
        .param("reason", t.exitReason() == null ? null : t.exitReason().name())
        .param("note", t.note())
        .param("opened", utc(t.openedAt()))
        .param("closed", utc(t.closedAt()))
        .param("updated", utc(t.updatedAt()))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ManagedTrade> find(long id) {
    return jdbc.sql("SELECT * FROM trade WHERE id = :id")
        .param("id", id)
        .query(JdbcTradeRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<ManagedTrade> findLive() {
    return jdbc.sql("SELECT * FROM trade WHERE status IN (" + LIVE + ") ORDER BY id")
        .query(JdbcTradeRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<ManagedTrade> recent(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT * FROM trade WHERE user_id = :user ORDER BY created_at DESC, id DESC"
                + " LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query(JdbcTradeRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void appendEvent(long tradeId, TradeEventType type, String detail, Instant at) {
    jdbc.sql(
            "INSERT INTO trade_event (trade_id, event_type, detail, at)"
                + " VALUES (:trade, :type, :detail, :at)")
        .param("trade", tradeId)
        .param("type", type.name())
        .param("detail", detail)
        .param("at", utc(at))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeEvent> events(long tradeId) {
    return jdbc.sql("SELECT * FROM trade_event WHERE trade_id = :trade ORDER BY at, id")
        .param("trade", tradeId)
        .query((rs, n) ->
            new TradeEvent(
                rs.getLong("id"),
                rs.getLong("trade_id"),
                TradeEventType.valueOf(rs.getString("event_type")),
                rs.getString("detail"),
                instant(rs, "at")))
        .list();
  }

  /** Maps one {@code trade} row. */
  private static ManagedTrade map(ResultSet rs, int rowNum) throws SQLException {
    long orderId = rs.getLong("exchange_order_id");
    boolean noOrderId = rs.wasNull();
    String reason = rs.getString("exit_reason");
    return new ManagedTrade(
        rs.getLong("id"),
        rs.getLong("pre_trade_check_id"),
        rs.getLong("decision_id"),
        rs.getObject("user_id", UUID.class),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        TradeStatus.valueOf(rs.getString("status")),
        rs.getString("client_order_id"),
        noOrderId ? null : orderId,
        rs.getLong("contracts"),
        rs.getLong("filled_contracts"),
        rs.getBigDecimal("contract_value"),
        rs.getBigDecimal("planned_entry"),
        rs.getBigDecimal("stop_price"),
        rs.getBigDecimal("take_profit_price"),
        rs.getBigDecimal("entry_price"),
        rs.getBigDecimal("exit_price"),
        rs.getBigDecimal("fees"),
        rs.getBigDecimal("pnl"),
        rs.getBigDecimal("risk_pct"),
        rs.getBigDecimal("risk_amount"),
        rs.getBigDecimal("equity_at_entry"),
        reason == null ? null : ExitReason.valueOf(reason),
        rs.getString("note"),
        instant(rs, "entry_expires_at"),
        instant(rs, "created_at"),
        instant(rs, "opened_at"),
        instant(rs, "closed_at"),
        instant(rs, "updated_at"));
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Converts a nullable instant for TIMESTAMPTZ parameters. */
  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
