package ai.tradepilot.notification.feed;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.basis.StrategyName;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link AlertFeed}.
 *
 * <p>It reads, never writes, the audit tables of other modules ({@code trade_event} with {@code
 * trade}, {@code discipline_event}, {@code ready_trade}, {@code daily_review}, {@code
 * trade_review}, {@code strategy_trial}). These tables are append-only logs kept for exactly this
 * kind of reader (debrief, go-live gate), so a read model here keeps the trading code free of any
 * alert call (ADR-0050). Its own table is {@code alert_cursor}.
 *
 * <p><b>Why {@code alert_cursor} exists:</b> the poller must remember, across restarts, the last
 * row it turned into an alert for each source; otherwise a restart would either resend old alerts
 * or skip new ones.
 */
@Repository
public class JdbcAlertFeed implements AlertFeed {

  private static final Instant EPOCH = Instant.EPOCH;

  /** Start of the {@code alert_cursor} source that marks one extended trial as told. */
  private static final String EXTENDED_MARK = FeedSource.TRIALS_EXTENDED.name() + ":";

  /** One row per trial, the parts of a playbook added up; the caller filters and groups. */
  private static final String TRIAL_COLUMNS =
      """
      SELECT max(t.adopted_strategy_id) AS id, a.user_id, a.symbol, a.style,
             COALESCE(max(a.playbook_id), max(a.candidate_id)) AS strategy_id,
             CASE WHEN max(a.playbook_id) IS NULL THEN max(a.strategy ->> 'family') END AS family,
             sum(t.open_trades) AS open, sum(t.closed_trades) AS closed, sum(t.wins) AS wins,
             sum(t.total_r) AS total_r, t.ended_at
      FROM strategy_trial t JOIN adopted_strategy a ON a.id = t.adopted_strategy_id
      """;

  private final JdbcClient jdbc;
  private final ExchangeOwner owner;
  private final StrategyBasisReader strategies;

  /**
   * @param jdbc client bound to the application data source
   * @param owner the exchange owner; reviews taught by another account are not sent (IR-02)
   * @param strategies the strategy each trade is based on (ADR-0129)
   */
  public JdbcAlertFeed(JdbcClient jdbc, ExchangeOwner owner, StrategyBasisReader strategies) {
    this.jdbc = jdbc;
    this.owner = owner;
    this.strategies = strategies;
  }

  /** {@inheritDoc} */
  @Override
  public Cursor head(FeedSource source) {
    return switch (source) {
      case TRADE_STEPS -> new Cursor(maxId("trade_event"), null);
      case DISCIPLINE -> new Cursor(maxId("discipline_event"), null);
      case READY_ARMED -> new Cursor(maxId("ready_trade"), null);
      case REVIEWS -> new Cursor(maxId("daily_review"), null);
      case STRATEGY_HEALTH -> new Cursor(maxId("strategy_health"), null);
      case TRADE_REVIEWS -> new Cursor(maxId("trade_review"), null);
      case READY_FIRED ->
          jdbc.sql(
                  """
                  SELECT id, closed_at FROM ready_trade WHERE status = 'FIRED'
                  ORDER BY closed_at DESC, id DESC LIMIT 1
                  """)
              .query((rs, n) -> new Cursor(rs.getLong("id"), instant(rs, "closed_at")))
              .optional()
              .orElse(new Cursor(0, EPOCH));
      case TRIALS_PASSED ->
          jdbc.sql(
                  """
                  SELECT adopted_strategy_id AS id, ended_at FROM strategy_trial
                  WHERE outcome = 'PASSED' ORDER BY ended_at DESC, adopted_strategy_id DESC LIMIT 1
                  """)
              .query((rs, n) -> new Cursor(rs.getLong("id"), instant(rs, "ended_at")))
              .optional()
              .orElse(new Cursor(0, EPOCH));
      case TRIALS_EXTENDED -> throw new IllegalArgumentException("Marked per trial, no cursor");
    };
  }

  /** {@inheritDoc} Only the first fill of a trade counts as "opened". */
  @Override
  public List<TradeStep> tradeSteps(Cursor after, int limit) {
    List<StepRow> rows =
        jdbc.sql(
                """
                SELECT e.id AS event_id, e.event_type, e.detail, e.at, t.id AS trade_id, t.decision_id, t.symbol,
                       t.direction, t.entry_price, t.stop_price, t.take_profit_price,
                       t.filled_contracts, t.risk_amount, t.exit_price, t.pnl, t.exit_reason,
                       t.opened_at, t.closed_at, s.target1_price, s.target2_price, s.target3_price,
                       COALESCE(a.ai_judgement->>'summary', a.ai_judgement->>'reasoning') AS reason
                FROM trade_event e JOIN trade t ON t.id = e.trade_id
                LEFT JOIN signal s ON s.analysis_run_id = t.decision_id
                LEFT JOIN analysis_run a ON a.id = t.decision_id
                WHERE e.id > :after
                  AND (e.event_type IN ('PARTIAL_EXIT', 'STOP_RESTORED', 'CLOSED')
                       OR (e.event_type = 'FILLED' AND NOT EXISTS (
                             SELECT 1 FROM trade_event f
                             WHERE f.trade_id = e.trade_id AND f.event_type = 'FILLED'
                               AND f.id < e.id)))
                ORDER BY e.id
                LIMIT :limit
                """)
            .param("after", after.lastId())
            .param("limit", limit)
            .query((rs, n) ->
                new StepRow(
                    rs.getLong("decision_id"),
                    new TradeStep(
                        rs.getLong("event_id"),
                        rs.getString("event_type"),
                        rs.getString("detail"),
                        instant(rs, "at"),
                        rs.getLong("trade_id"),
                        rs.getString("symbol"),
                        rs.getString("direction"),
                        rs.getBigDecimal("entry_price"),
                        rs.getBigDecimal("stop_price"),
                        rs.getBigDecimal("take_profit_price"),
                        rs.getLong("filled_contracts"),
                        rs.getBigDecimal("risk_amount"),
                        rs.getBigDecimal("exit_price"),
                        rs.getBigDecimal("pnl"),
                        rs.getString("exit_reason"),
                        new TradeStep.TradePlan(
                            rs.getBigDecimal("target1_price"),
                            rs.getBigDecimal("target2_price"),
                            rs.getBigDecimal("target3_price"),
                            rs.getString("reason"),
                            instant(rs, "opened_at"),
                            instant(rs, "closed_at"),
                            null))))
            .list();
    // The strategies come in one second query, so the words stay in one place (ADR-0129).
    Map<Long, StrategyBasis> bases =
        strategies.byDecision(rows.stream().map(StepRow::decisionId).distinct().toList());
    return rows.stream().map(r -> r.step().withStrategy(bases.get(r.decisionId()))).toList();
  }

  /** A trade step with the decision it came from, to look up its strategy. */
  private record StepRow(long decisionId, TradeStep step) {}

  /** {@inheritDoc} */
  @Override
  public List<DisciplineStep> discipline(Cursor after, int limit) {
    return jdbc.sql(
            """
            SELECT e.id, e.event_type, e.reason, e.detail, e.occurred_at,
                   (SELECT p.reason FROM discipline_event p
                    WHERE p.user_id IS NOT DISTINCT FROM e.user_id
                      AND p.event_type = 'STATE_CHANGED' AND p.id < e.id
                    ORDER BY p.id DESC LIMIT 1) AS previous_state
            FROM discipline_event e
            WHERE e.id > :after
              AND e.event_type IN ('KILL', 'STATE_CHANGED', 'RECOVERY_MODE_ON', 'RECOVERY_MODE_OFF')
            ORDER BY e.id
            LIMIT :limit
            """)
        .param("after", after.lastId())
        .param("limit", limit)
        .query((rs, n) ->
            new DisciplineStep(
                rs.getLong("id"),
                rs.getString("event_type"),
                rs.getString("reason"),
                rs.getString("detail"),
                rs.getString("previous_state"),
                instant(rs, "occurred_at")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<ReadyTradeRow> readyArmed(Cursor after, int limit) {
    return jdbc.sql(
            "SELECT *, NULL AS not_taken FROM ready_trade WHERE id > :after ORDER BY id LIMIT :limit")
        .param("after", after.lastId())
        .param("limit", limit)
        .query(JdbcAlertFeed::readyTrade)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<ReadyTradeRow> readyFired(Cursor after, int limit) {
    // A trade still being checked (ADR-0134) waits for its answer, and later ones wait behind it so
    // the cursor never passes it. After two minutes without a decision it is reported anyway.
    return jdbc.sql(
            """
            SELECT r.*, CASE WHEN a.outcome = 'SKIPPED' THEN a.skip_detail END AS not_taken
              FROM ready_trade r LEFT JOIN analysis_run a ON a.id = r.fired_decision_id
             WHERE r.status = 'FIRED' AND r.closed_at IS NOT NULL
               AND (r.closed_at, r.id) > (:at, :id)
               AND r.closed_at < COALESCE(
                     (SELECT min(c.closed_at) FROM ready_trade c
                       WHERE c.status = 'FIRED' AND c.fired_decision_id IS NULL
                         AND c.closed_at > now() - interval '2 minutes'), 'infinity')
             ORDER BY r.closed_at, r.id
             LIMIT :limit
            """)
        .param("at", utc(after.lastAt() == null ? EPOCH : after.lastAt()))
        .param("id", after.lastId())
        .param("limit", limit)
        .query(JdbcAlertFeed::readyTrade)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<ReviewRow> reviews(Cursor after, int limit) {
    return jdbc.sql(
            "SELECT id, review_date, report FROM daily_review WHERE id > :after"
                // IR-02: a review taught by another account's private inputs is not sent.
                + " AND (NOT owner_inputs OR inputs_from = CAST(:owner AS uuid))"
                + " ORDER BY id LIMIT :limit")
        .param("after", after.lastId())
        .param("owner", owner.id().orElse(null), java.sql.Types.OTHER)
        .param("limit", limit)
        .query((rs, n) ->
            new ReviewRow(
                rs.getLong("id"),
                rs.getObject("review_date", LocalDate.class),
                rs.getString("report")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<StrategyHealthRow> strategyActions(Cursor after, int limit) {
    // The parts of one playbook are checked together and share symbol, style and time: keep the
    // first row of each such group only.
    return jdbc.sql(
            """
            SELECT h.id, h.symbol, h.style, h.action, h.report ->> 'description' AS description,
                   h.report ->> 'reason' AS reason, h.report ->> 'outcome' AS outcome
            FROM strategy_health h
            WHERE h.id > :after AND h.action <> 'NONE'
              AND NOT EXISTS (SELECT 1 FROM strategy_health o WHERE o.user_id = h.user_id
                  AND o.symbol = h.symbol AND o.style = h.style AND o.checked_at = h.checked_at
                  AND o.action <> 'NONE' AND o.id < h.id)
            ORDER BY h.id LIMIT :limit
            """)
        .param("after", after.lastId())
        .param("limit", limit)
        .query((rs, n) ->
            new StrategyHealthRow(
                rs.getLong("id"),
                rs.getString("symbol"),
                rs.getString("style"),
                rs.getString("action"),
                rs.getString("description"),
                rs.getString("reason"),
                rs.getString("outcome")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeReviewRow> tradeReviews(Cursor after, int limit) {
    return jdbc.sql(
            """
            SELECT r.id, t.symbol, t.direction, t.pnl, r.went_right, r.went_wrong, r.lesson
              FROM trade_review r JOIN trade t ON t.id = r.trade_id
             WHERE r.id > :after AND r.by_ai
               AND r.reviewed_at < t.closed_at + interval '45 minutes'
             ORDER BY r.id LIMIT :limit
            """)
        .param("after", after.lastId())
        .param("limit", limit)
        .query((rs, n) ->
            new TradeReviewRow(
                rs.getLong("id"),
                rs.getString("symbol"),
                rs.getString("direction"),
                rs.getBigDecimal("pnl"),
                rs.getString("went_right"),
                rs.getString("went_wrong"),
                rs.getString("lesson")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<TrialRow> trialsPassed(Cursor after, int limit) {
    // The parts of a playbook end in one statement, so they share the time.
    return jdbc.sql(
            TRIAL_COLUMNS
                + """
                WHERE t.outcome = 'PASSED' AND (t.ended_at, t.adopted_strategy_id) > (:at, :id)
                GROUP BY a.user_id, a.symbol, a.style, t.ended_at
                ORDER BY t.ended_at, id LIMIT :limit
                """)
        .param("at", utc(after.lastAt() == null ? EPOCH : after.lastAt()))
        .param("id", after.lastId())
        .param("limit", limit)
        .query(JdbcAlertFeed::trial)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<TrialRow> trialsExtended(int limit) {
    // A trial checked after its planned end and still running was extended: the same check would
    // have ended it otherwise. The minute leaves that check the time to do so.
    return jdbc.sql(
            TRIAL_COLUMNS
                + """
                WHERE t.ended_at IS NULL AND a.retired_at IS NULL
                GROUP BY a.user_id, a.symbol, a.style, t.ended_at
                HAVING bool_and(COALESCE(t.checked_at >= t.ends_at
                                         AND t.checked_at < now() - interval '1 minute', FALSE))
                   AND NOT EXISTS (SELECT 1 FROM alert_cursor c
                                   WHERE c.source = :mark || max(t.adopted_strategy_id))
                ORDER BY id LIMIT :limit
                """)
        .param("mark", EXTENDED_MARK)
        .param("limit", limit)
        .query(JdbcAlertFeed::trial)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void markTrialExtended(long id) {
    save(EXTENDED_MARK + id, new Cursor(id, null));
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Cursor> cursor(FeedSource source) {
    return jdbc.sql("SELECT last_id, last_at FROM alert_cursor WHERE source = :source")
        .param("source", source.name())
        .query((rs, n) -> new Cursor(rs.getLong("last_id"), instant(rs, "last_at")))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void saveCursor(FeedSource source, Cursor cursor) {
    save(source.name(), cursor);
  }

  /** Stores one row of {@code alert_cursor}. */
  private void save(String source, Cursor cursor) {
    jdbc.sql(
            """
            INSERT INTO alert_cursor (source, last_id, last_at, updated_at)
            VALUES (:source, :id, :at, now())
            ON CONFLICT (source) DO UPDATE
                SET last_id = EXCLUDED.last_id, last_at = EXCLUDED.last_at,
                    updated_at = EXCLUDED.updated_at
            """)
        .param("source", source)
        .param("id", cursor.lastId())
        .param("at", utc(cursor.lastAt()))
        .update();
  }

  /** Highest id of a table, 0 when empty. The table name is a constant, never user input. */
  private long maxId(String table) {
    return jdbc.sql("SELECT COALESCE(MAX(id), 0) FROM " + table).query(Long.class).single();
  }

  /** Maps a {@code ready_trade} row. */
  private static ReadyTradeRow readyTrade(ResultSet rs, int rowNum) throws SQLException {
    return new ReadyTradeRow(
        rs.getLong("id"),
        rs.getString("symbol"),
        rs.getString("direction"),
        rs.getBigDecimal("trigger_price"),
        rs.getBigDecimal("stop_price"),
        rs.getBigDecimal("target1_price"),
        rs.getBigDecimal("target3_price"),
        instant(rs, "expires_at"),
        instant(rs, "closed_at"),
        strategyName(rs.getString("setup_type")),
        rs.getString("reason"),
        rs.getString("not_taken"));
  }

  /** Maps a row of {@link #TRIAL_COLUMNS}. */
  private static TrialRow trial(ResultSet rs, int rowNum) throws SQLException {
    return new TrialRow(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        rs.getString("symbol"),
        rs.getString("style"),
        rs.getString("strategy_id"),
        rs.getString("family"),
        rs.getInt("open"),
        rs.getInt("closed"),
        rs.getInt("wins"),
        rs.getDouble("total_r"),
        instant(rs, "ended_at"));
  }

  /** The plain name of a waiting trade's setup. */
  private static String strategyName(String setupType) {
    StrategyName words = StrategyName.of(SetupType.valueOf(setupType));
    return words == null ? null : words.name();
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
