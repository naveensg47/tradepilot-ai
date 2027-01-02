package ai.tradepilot.execution.precheck;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.discipline.TradeLedger;
import ai.tradepilot.risk.results.TradeResult;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Phase 2b {@link TradeLedger}: the trades the autopilot <i>would</i> have taken. A trade is a
 * signal the pre-trade check allowed for the account; its outcome is the signal tracker's paper
 * trade on live prices (ADR-0019). Profit is the result in R times the risk the check allowed:
 *
 * <pre>
 *   pnl = result_r × reference equity × allowed risk % ÷ 100
 * </pre>
 *
 * <p>So the discipline layer (loss limit, trade count, cooldown, no size-up after a loss) is
 * exercised end to end before any order exists. Since Phase 2c it counts only checks made in paper
 * mode; checks made in exchange mode became real trades, counted by {@code ExchangeTradeLedger}.
 * {@code AutopilotTradeLedger} adds the two up for counts and streaks, and reads profit per mode
 * (IR-17).
 *
 * <p>An entry that never filled ({@code EXPIRED}) is neither open nor a closed trade, but it still
 * counts towards the day's trades, because the autopilot would have sent it.
 */
@Component
public class PaperTradeLedger implements TradeLedger {

  private static final String ALLOWED =
      " FROM pre_trade_check c JOIN signal s ON s.analysis_run_id = c.decision_id"
          + " WHERE c.user_id = :user AND c.allowed AND c.trading_mode = 'PAPER'";
  private static final String CLOSED =
      ALLOWED
          + " AND s.status IN ('STOPPED', 'TARGET_HIT', 'TIMED_OUT') AND s.result_r IS NOT NULL";
  private static final String PNL = "s.result_r * s.reference_equity * c.allowed_risk_pct / 100";

  private final JdbcClient jdbc;
  private final BigDecimal startingEquity;

  /**
   * @param jdbc client bound to the application data source
   * @param signals the reference equity paper trades are sized for
   */
  public PaperTradeLedger(JdbcClient jdbc, SignalSettings signals) {
    this.jdbc = jdbc;
    this.startingEquity = signals.referenceEquity();
  }

  /** {@inheritDoc} Starting paper equity plus every paper trade closed before {@code at}. */
  @Override
  public BigDecimal equityAt(UUID userId, Instant at) {
    BigDecimal pnl =
        jdbc.sql("SELECT COALESCE(SUM(" + PNL + "), 0)" + CLOSED + " AND s.closed_at < :at")
            .param("user", userId)
            .param("at", utc(at))
            .query(BigDecimal.class)
            .single();
    return startingEquity.add(pnl);
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal realizedPnlSince(UUID userId, Instant since) {
    return jdbc.sql("SELECT COALESCE(SUM(" + PNL + "), 0)" + CLOSED + " AND s.closed_at >= :since")
        .param("user", userId)
        .param("since", utc(since))
        .query(BigDecimal.class)
        .single();
  }

  /** {@inheritDoc} Running total over closed paper trades in close order (IR-18). */
  @Override
  public BigDecimal peakRealizedPnlSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT GREATEST(COALESCE(MAX(running), 0), 0) FROM (SELECT SUM("
                + PNL
                + ") OVER (ORDER BY s.closed_at, c.id) AS running"
                + CLOSED
                + " AND s.closed_at >= :since) t")
        .param("user", userId)
        .param("since", utc(since))
        .query(BigDecimal.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal lowestRealizedPnlSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT LEAST(COALESCE(MIN(running), 0), 0) FROM (SELECT SUM("
                + PNL
                + ") OVER (ORDER BY s.closed_at, c.id) AS running"
                + CLOSED
                + " AND s.closed_at >= :since) t")
        .param("user", userId)
        .param("since", utc(since))
        .query(BigDecimal.class)
        .single();
  }

  /** {@inheritDoc} Closed paper trades in close order (ADR-0110). */
  @Override
  public List<BigDecimal> closedPnlsSince(UUID userId, Instant since) {
    return jdbc.sql(
            "SELECT "
                + PNL
                + " AS pnl"
                + CLOSED
                + " AND s.closed_at >= :since ORDER BY s.closed_at, c.id")
        .param("user", userId)
        .param("since", utc(since))
        .query(BigDecimal.class)
        .list();
  }

  /**
   * {@inheritDoc} A paper signal whose entry was never reached (EXPIRED) is not counted (ADR-0053).
   */
  @Override
  public int entriesSince(UUID userId, Instant since) {
    Integer count =
        jdbc.sql(
                "SELECT count(*)"
                    + ALLOWED
                    + " AND s.status <> 'EXPIRED' AND c.checked_at >= :since")
            .param("user", userId)
            .param("since", utc(since))
            .query(Integer.class)
            .single();
    return count == null ? 0 : count;
  }

  /** {@inheritDoc} */
  @Override
  public List<ClosedTrade> recentClosed(UUID userId, int limit) {
    return closed(userId, "", limit);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ClosedTrade> lastTrendTrade(UUID userId) {
    return closed(userId, " AND s.setup_type = 'MULTI_DAY_BREAKOUT'", 1).stream().findFirst();
  }

  /**
   * Newest closed trades, newest first.
   *
   * @param filter extra SQL condition; a constant of this class, never user input
   */
  private List<ClosedTrade> closed(UUID userId, String filter, int limit) {
    return jdbc.sql(
            "SELECT s.symbol, s.closed_at, "
                + PNL
                + " AS pnl, c.allowed_risk_pct / COALESCE(c.results_share, 1) AS allowed_risk_pct"
                + CLOSED
                + filter
                + " ORDER BY s.closed_at DESC, c.id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, n) ->
            new ClosedTrade(
                rs.getString("symbol"),
                rs.getObject("closed_at", OffsetDateTime.class).toInstant(),
                rs.getBigDecimal("pnl"),
                rs.getBigDecimal("allowed_risk_pct").stripTrailingZeros()))
        .list();
  }

  /** {@inheritDoc} A paper trade's own result in multiples of its risk (ADR-0019). */
  @Override
  public List<TradeResult> recentResults(UUID userId, String symbol, int limit) {
    return jdbc.sql(
            "SELECT s.trading_style, s.result_r"
                + CLOSED
                + " AND s.symbol = :symbol AND s.setup_type NOT IN ('MULTI_DAY_BREAKOUT', 'RANGE_TRIAL', 'NEWS_FIRST_MOVE', 'GOLD_NIGHT_RETURN')"
                + " ORDER BY s.closed_at DESC, c.id DESC LIMIT :limit")
        .param("user", userId)
        .param("symbol", symbol)
        .param("limit", limit)
        .query((rs, n) ->
            new TradeResult(style(rs.getString("trading_style")), rs.getBigDecimal("result_r")))
        .list();
  }

  /** {@inheritDoc} Allowed signals still waiting for entry or in a paper trade. */
  @Override
  public List<String> openSymbols(UUID userId) {
    return jdbc.sql("SELECT s.symbol" + ALLOWED + " AND s.status IN ('NEW', 'ACTIVE')")
        .param("user", userId)
        .query(String.class)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<OpenTrade> openTrades(UUID userId) {
    return jdbc.sql(
            "SELECT s.symbol, s.direction, c.allowed_risk_pct"
                + ALLOWED
                + " AND s.status IN ('NEW', 'ACTIVE')")
        .param("user", userId)
        .query((rs, row) ->
            new OpenTrade(
                rs.getString("symbol"),
                Direction.valueOf(rs.getString("direction")),
                rs.getBigDecimal("allowed_risk_pct")))
        .list();
  }

  /** The trade type as stored; {@code null} for signals made before ADR-0114. */
  private static TradingStyle style(String stored) {
    return stored == null ? null : TradingStyle.valueOf(stored);
  }

  /** Converts an instant for TIMESTAMPTZ parameters. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
