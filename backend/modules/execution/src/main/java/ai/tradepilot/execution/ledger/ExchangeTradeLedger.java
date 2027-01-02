package ai.tradepilot.execution.ledger;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.execution.trade.TradeStatus;
import ai.tradepilot.risk.discipline.TradeLedger;
import ai.tradepilot.risk.results.TradeResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The real trades an account sent to the exchange (table {@code trade}), as the discipline layer
 * counts them. Profit is the realised profit after fees that reconciliation stored when the trade
 * closed.
 *
 * <p>Equity is not known from trades alone; {@link AutopilotTradeLedger} takes it from the wallet.
 * {@link #equityAt} here returns only the profit of trades closed since {@code at}, which that
 * class subtracts from the current balance.
 *
 * <p>Only the trades of the Delta account in use count (ADR-0109): testnet losses never use up the
 * real account's daily loss limit, and testnet profit never loosens it.
 */
@Component
public class ExchangeTradeLedger implements TradeLedger {

  private static final String ENTERED =
      quoted(TradeStatus.ENTERED.stream().map(Enum::name).toList());
  private static final String ENDED_BEFORE_FILL =
      quoted(TradeStatus.ENDED_BEFORE_FILL.stream().map(Enum::name).toList());
  private static final String OPEN = "'PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN'";

  /** The signal behind a trade {@code t}, by setup type; the type follows as a literal. */
  private static final String SETUP =
      "SELECT 1 FROM signal s WHERE s.analysis_run_id = t.decision_id AND s.setup_type = ";

  private final JdbcClient jdbc;
  private final ExchangeVenueSource venues;

  /**
   * @param jdbc client bound to the application data source
   * @param venues which Delta account is in use (ADR-0109)
   */
  @Autowired
  public ExchangeTradeLedger(JdbcClient jdbc, ExchangeVenueSource venues) {
    this.jdbc = jdbc;
    this.venues = venues;
  }

  /**
   * Testnet-only constructor for tests.
   *
   * @param jdbc client bound to the application data source
   */
  public ExchangeTradeLedger(JdbcClient jdbc) {
    this(jdbc, () -> ExchangeVenue.TESTNET);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Here: profit of the trades closed since {@code at} (see the class comment).
   */
  @Override
  public BigDecimal equityAt(UUID userId, Instant at) {
    return realizedPnlSince(userId, at);
  }

  /**
   * The balance worked out from the newest trade: what the account held when it was sent, plus the
   * profit of every trade closed since. Stands in until the wallet is read after a start.
   *
   * @param userId account owner
   * @return the balance, or empty when no trade recorded one on the account in use
   */
  public Optional<BigDecimal> recordedBalance(UUID userId) {
    return jdbc.sql(
            "SELECT t.equity_at_entry + COALESCE((SELECT SUM(c.pnl) FROM trade c WHERE c.user_id ="
                + " t.user_id AND c.venue = t.venue AND c.status = 'CLOSED' AND c.pnl IS NOT NULL"
                + " AND c.closed_at >= t.created_at), 0) FROM trade t WHERE t.user_id = :user"
                + " AND t.venue = :venue AND t.equity_at_entry IS NOT NULL"
                + " ORDER BY t.created_at DESC, t.id DESC LIMIT 1")
        .param("user", userId)
        .param("venue", venues.current().name())
        .query(BigDecimal.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal realizedPnlSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT COALESCE(SUM(pnl), 0) FROM trade WHERE user_id = :user AND venue = :venue AND status = 'CLOSED'"
                + " AND pnl IS NOT NULL AND closed_at >= :since")
        .param("user", userId)
        .param("venue", venues.current().name())
        .param("since", utc(since))
        .query(BigDecimal.class)
        .single();
  }

  /** {@inheritDoc} Running total over closed trades in close order (IR-18). */
  @Override
  public BigDecimal peakRealizedPnlSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT GREATEST(COALESCE(MAX(running), 0), 0) FROM (SELECT SUM(pnl) OVER (ORDER BY"
                + " closed_at, id) AS running FROM trade WHERE user_id = :user AND venue = :venue AND status ="
                + " 'CLOSED' AND pnl IS NOT NULL AND closed_at >= :since) t")
        .param("user", userId)
        .param("venue", venues.current().name())
        .param("since", utc(since))
        .query(BigDecimal.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal lowestRealizedPnlSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT LEAST(COALESCE(MIN(running), 0), 0) FROM (SELECT SUM(pnl) OVER (ORDER BY"
                + " closed_at, id) AS running FROM trade WHERE user_id = :user AND venue = :venue AND status ="
                + " 'CLOSED' AND pnl IS NOT NULL AND closed_at >= :since) t")
        .param("user", userId)
        .param("venue", venues.current().name())
        .param("since", utc(since))
        .query(BigDecimal.class)
        .single();
  }

  /** {@inheritDoc} Closed real trades in close order (ADR-0110). */
  @Override
  public List<BigDecimal> closedPnlsSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT pnl FROM trade WHERE user_id = :user AND venue = :venue AND status = 'CLOSED'"
                + " AND pnl IS NOT NULL AND closed_at >= :since ORDER BY closed_at, id")
        .param("user", userId)
        .param("venue", venues.current().name())
        .param("since", utc(since))
        .query(BigDecimal.class)
        .list();
  }

  /**
   * {@inheritDoc} Trades sent to the exchange that may fill or did fill; an entry that expired or
   * was cancelled with nothing filled is not counted (ADR-0053).
   */
  @Override
  public int entriesSince(UUID userId, Instant since) {
    Integer count =
        jdbc.sql(
                "SELECT count(*) FROM trade WHERE user_id = :user AND venue = :venue AND (status IN ("
                    + ENTERED
                    + ") OR (status IN ("
                    + ENDED_BEFORE_FILL
                    + ") AND filled_contracts > 0)) AND created_at >= :since")
            .param("user", userId)
            .param("venue", venues.current().name())
            .param("since", utc(since))
            .query(Integer.class)
            .single();
    return count == null ? 0 : count;
  }

  /** {@inheritDoc} */
  @Override
  public List<ClosedTrade> recentClosed(UUID userId, int limit) {
    return closed(userId, "NOT EXISTS (" + SETUP + "'RANGE_TRIAL')", limit);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ClosedTrade> lastTrendTrade(UUID userId) {
    return closed(userId, "EXISTS (" + SETUP + "'MULTI_DAY_BREAKOUT')", 1).stream().findFirst();
  }

  /**
   * Newest closed trades, newest first.
   *
   * @param filter SQL condition on the trade {@code t}; a constant of this class, never user input
   */
  private List<ClosedTrade> closed(UUID userId, String filter, int limit) {
    return jdbc.sql(
            "SELECT t.symbol, t.closed_at, t.pnl, t.risk_pct / COALESCE(c.results_share, 1) AS risk_pct"
                + " FROM trade t JOIN pre_trade_check c ON c.id = t.pre_trade_check_id"
                + " WHERE t.user_id = :user AND t.venue = :venue AND t.status = 'CLOSED'"
                + " AND t.pnl IS NOT NULL AND "
                + filter
                + " ORDER BY t.closed_at DESC, t.id DESC LIMIT :limit")
        .param("user", userId)
        .param("venue", venues.current().name())
        .param("limit", limit)
        .query((rs, n) ->
            new ClosedTrade(
                rs.getString("symbol"),
                rs.getObject("closed_at", OffsetDateTime.class).toInstant(),
                rs.getBigDecimal("pnl"),
                rs.getBigDecimal("risk_pct").stripTrailingZeros()))
        .list();
  }

  /** {@inheritDoc} Profit after fees over the money the trade risked when it was sent. */
  @Override
  public List<TradeResult> recentResults(UUID userId, String symbol, int limit) {
    return jdbc.sql(
            "SELECT s.trading_style, t.pnl / t.risk_amount AS result_r FROM trade t"
                + " JOIN signal s ON s.analysis_run_id = t.decision_id"
                + " WHERE t.user_id = :user AND t.venue = :venue AND t.symbol = :symbol"
                + " AND t.status = 'CLOSED' AND t.pnl IS NOT NULL AND t.risk_amount > 0"
                + " AND s.setup_type NOT IN ('MULTI_DAY_BREAKOUT', 'RANGE_TRIAL', 'NEWS_FIRST_MOVE', 'GOLD_NIGHT_RETURN')"
                + " ORDER BY t.closed_at DESC, t.id DESC LIMIT :limit")
        .param("user", userId)
        .param("venue", venues.current().name())
        .param("symbol", symbol)
        .param("limit", limit)
        .query((rs, n) ->
            new TradeResult(style(rs.getString("trading_style")), rs.getBigDecimal("result_r")))
        .list();
  }

  /** {@inheritDoc} Trades being placed, waiting for entry or open. */
  @Override
  public List<String> openSymbols(UUID userId) {
    return jdbc.sql(
            "SELECT symbol FROM trade WHERE user_id = :user AND venue = :venue AND status IN ("
                + OPEN
                + ")")
        .param("user", userId)
        .param("venue", venues.current().name())
        .query(String.class)
        .list();
  }

  /**
   * {@inheritDoc} Trades being placed, waiting for entry or open. A sideways trial trade counts
   * with the little it really risks, not the risk it was allowed (ADR-0146), so it leaves room for
   * the other market.
   */
  @Override
  public List<OpenTrade> openTrades(UUID userId) {
    return jdbc.sql(
            "SELECT t.symbol, t.direction, CASE WHEN EXISTS (SELECT 1 FROM signal s"
                + " WHERE s.analysis_run_id = t.decision_id AND s.setup_type = 'RANGE_TRIAL')"
                + " THEN COALESCE(t.risk_amount * 100 / NULLIF(t.equity_at_entry, 0), t.risk_pct)"
                + " ELSE t.risk_pct END AS risk_pct FROM trade t"
                + " WHERE t.user_id = :user AND t.venue = :venue AND t.status IN ("
                + OPEN
                + ")")
        .param("user", userId)
        .param("venue", venues.current().name())
        .query((rs, row) ->
            new OpenTrade(
                rs.getString("symbol"),
                Direction.valueOf(rs.getString("direction")),
                rs.getBigDecimal("risk_pct")))
        .list();
  }

  /** The trade type as stored; {@code null} for signals made before ADR-0114. */
  private static TradingStyle style(String stored) {
    return stored == null ? null : TradingStyle.valueOf(stored);
  }

  /** Quotes names for an SQL IN list. */
  private static String quoted(List<String> names) {
    return names.stream().map(n -> "'" + n + "'").collect(Collectors.joining(", "));
  }

  /** Converts an instant for TIMESTAMPTZ parameters. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
