package ai.tradepilot.execution.trade;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL implementation of {@link TradeRepository} on tables {@code trade} and {@code
 * trade_event}. Why the tables exist is documented on {@link ManagedTrade} and {@link TradeEvent}.
 *
 * <p>Column {@code trade.venue} (Flyway V62, ADR-0109) records which Delta account, testnet or
 * real, a trade was sent to. It is stamped on insert from the account in use, and never changes.
 *
 * <p>Column {@code trade.price_shift} (Flyway V65, ADR-0113) records how far a testnet trade's
 * prices were moved from the real market's when it was sent.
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
  private final ObjectProvider<ExchangeVenueSource> venues;

  /** Notes the market's bid and ask at trade events; {@code null} in tests without it. */
  private QuoteRecorder recorder;

  /** Switches the quote notes on (ADR-0187). A setter, so tests can build the store without it. */
  @Autowired(required = false)
  void attachRecorder(QuoteRecorder recorder) {
    this.recorder = recorder;
  }

  /**
   * @param jdbc client bound to the application data source
   * @param venues which Delta account is in use (looked up lazily: it reads this repository)
   */
  @Autowired
  public JdbcTradeRepository(JdbcClient jdbc, ObjectProvider<ExchangeVenueSource> venues) {
    this.jdbc = jdbc;
    this.venues = venues;
  }

  /**
   * Testnet-only constructor for tests.
   *
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
    this.venues = null;
  }

  /** The account in use now; the testnet when nothing decides. */
  private ExchangeVenue venueNow() {
    ExchangeVenueSource source = venues == null ? null : venues.getIfAvailable();
    return source == null ? ExchangeVenue.TESTNET : source.current();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ManagedTrade> insert(ManagedTrade t) {
    return jdbc.sql(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                + " status, client_order_id, contracts, planned_entry, stop_price,"
                + " take_profit_price, risk_pct, note, entry_expires_at, created_at, updated_at,"
                + " venue)"
                + " VALUES (:check, :decision, :user, :symbol, :direction, :status, :cid,"
                + " :contracts, :entry, :stop, :tp, :risk, :note, :expires, :created, :updated,"
                + " :venue)"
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
        .param("venue", venueNow().name())
        .query(Long.class)
        .optional()
        .map(t::withId);
  }

  /** {@inheritDoc} */
  @Override
  public ExchangeVenue venueOf(long tradeId) {
    return jdbc.sql("SELECT venue FROM trade WHERE id = :id")
        .param("id", tradeId)
        .query(String.class)
        .optional()
        .map(ExchangeVenue::valueOf)
        .orElse(ExchangeVenue.TESTNET);
  }

  /** {@inheritDoc} */
  @Override
  public Map<Long, ExchangeVenue> venuesOf(Collection<Long> tradeIds) {
    Map<Long, ExchangeVenue> out = new HashMap<>();
    if (tradeIds.isEmpty()) {
      return out;
    }
    jdbc.sql("SELECT id, venue FROM trade WHERE id IN (:ids)")
        .param("ids", List.copyOf(tradeIds))
        .query((rs, n) -> out.put(rs.getLong("id"), ExchangeVenue.valueOf(rs.getString("venue"))))
        .list();
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public void recordPriceShift(long tradeId, BigDecimal shift) {
    jdbc.sql("UPDATE trade SET price_shift = :shift WHERE id = :id")
        .param("shift", shift)
        .param("id", tradeId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<BigDecimal> priceShiftOf(long tradeId) {
    return jdbc.sql("SELECT price_shift FROM trade WHERE id = :id AND price_shift IS NOT NULL")
        .param("id", tradeId)
        .query(BigDecimal.class)
        .optional();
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
  public List<ManagedTrade> closedUncorrected(
      UUID userId, ExchangeVenue venue, Instant closedBefore) {
    return jdbc.sql(
            "SELECT * FROM trade t WHERE user_id = :user AND venue = :venue AND status = 'CLOSED'"
                + " AND closed_at < :before AND NOT EXISTS (SELECT 1 FROM trade_event e"
                + " WHERE e.trade_id = t.id AND e.event_type = 'RESULT_CORRECTED')"
                + " ORDER BY closed_at DESC, id DESC")
        .param("user", userId)
        .param("venue", venue.name())
        .param("before", utc(closedBefore))
        .query(JdbcTradeRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<ManagedTrade> recent(UUID userId, ExchangeVenue venue, TimeRange range, int limit) {
    List<String> finished = new ArrayList<>();
    Map<String, Object> params = new HashMap<>(Map.of("user", userId, "limit", limit));
    if (range.from() != null) {
      finished.add("COALESCE(closed_at, created_at) >= :from");
      params.put("from", utc(range.from()));
    }
    if (range.to() != null) {
      finished.add("COALESCE(closed_at, created_at) < :to");
      params.put("to", utc(range.to()));
    }
    if (venue != null) {
      finished.add("venue = :venue");
      params.put("venue", venue.name());
    }
    String matching =
        finished.isEmpty()
            ? ""
            : " AND (status IN (" + LIVE + ") OR (" + String.join(" AND ", finished) + "))";
    return jdbc.sql(
            "SELECT * FROM trade WHERE user_id = :user"
                + matching
                + " ORDER BY created_at DESC, id DESC LIMIT :limit")
        .params(params)
        .query(JdbcTradeRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Map<Long, ManagedTrade> byDecisions(UUID userId, Collection<Long> decisionIds) {
    Map<Long, ManagedTrade> out = new HashMap<>();
    if (decisionIds.isEmpty()) {
      return out;
    }
    jdbc.sql("SELECT * FROM trade WHERE user_id = :user AND decision_id IN (:decisions)")
        .param("user", userId)
        .param("decisions", List.copyOf(decisionIds))
        .query(JdbcTradeRepository::map)
        .list()
        .forEach(t -> out.put(t.decisionId(), t));
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public void appendEvent(long tradeId, TradeEventType type, String detail, Instant at) {
    var snapshot = recorder == null ? null : recorder.snapshot(type);
    jdbc.sql(
            "INSERT INTO trade_event (trade_id, event_type, detail, at)"
                + " VALUES (:trade, :type, :detail, :at)")
        .param("trade", tradeId)
        .param("type", type.name())
        .param("detail", detail)
        .param("at", utc(at))
        .update();
    if (snapshot != null) recorder.enqueue(tradeId, type, at, snapshot);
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
