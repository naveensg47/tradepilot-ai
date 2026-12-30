package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupReplay;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.checklist.Checklist;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * PostgreSQL implementation of {@link DecisionRepository} with plain JDBC, like the rest of the
 * platform (ADR-0010). Nested values (indicators, market context, AI verdict) are JSONB columns:
 * they are read whole and never queried field by field, so separate tables would add joins and no
 * value. Why each table exists is documented on {@link Decision} and {@link TradeSignal}.
 */
@Repository
public class JdbcDecisionRepository implements DecisionRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcDecisionRepository.class);

  private static final String INSERT_RUN =
      """
      INSERT INTO analysis_run (symbol, timeframe, candle_open_time, decided_at, close_price,
        regime, regime_reason, indicators, market_context, outcome, skip_reason, skip_detail,
        ai_judgement, ai_model, ai_input_tokens, ai_output_tokens, ai_latency_ms, prompt_version,
        big_picture, price_action)
      VALUES (:symbol, :timeframe, :candleOpenTime, :decidedAt, :closePrice,
        :regime, :regimeReason, CAST(:indicators AS JSONB), CAST(:context AS JSONB), :outcome,
        :skipReason, :skipDetail, CAST(:judgement AS JSONB), :aiModel, :aiIn, :aiOut, :aiLatency,
        :promptVersion, CAST(:bigPicture AS JSONB), CAST(:priceAction AS JSONB))
      """;

  private static final String INSERT_SIGNAL =
      """
      INSERT INTO signal (analysis_run_id, symbol, timeframe, direction, setup_type, conviction,
        entry_price, stop_price, target1_price, target2_price, target3_price, risk_per_unit,
        reward_to_risk, opposing_level, size_contracts, risk_amount, notional, leverage,
        capped_by_leverage, reference_equity, status, created_at, checklist_score, checklist,
        adopted_strategy_id, strategy_candidate, break_even_at_r, time_stop_bars, trading_style,
        style_timeframe, style_atr)
      VALUES (:runId, :symbol, :timeframe, :direction, :setupType, :conviction,
        :entry, :stop, :t1, :t2, :t3, :risk, :rr, :opposing, :contracts, :riskAmount, :notional,
        :leverage, :capped, :equity, :status, :createdAt, :checklistScore,
        CAST(:checklist AS JSONB), :adoptedId, :candidate, :breakEvenAtR, :timeStopBars,
        :tradingStyle, :styleTimeframe, :styleAtr)
      """;

  private static final String SELECT =
      """
      SELECT r.*, s.direction, s.setup_type, s.conviction, s.entry_price, s.stop_price,
        s.target1_price, s.target2_price, s.target3_price, s.risk_per_unit, s.reward_to_risk,
        s.opposing_level, s.size_contracts, s.risk_amount, s.notional, s.leverage,
        s.capped_by_leverage, s.reference_equity, s.status, s.best_target, s.activated_at,
        s.closed_at, s.exit_price, s.result_r, s.max_favourable_r, s.max_adverse_r,
        s.checklist_score, s.checklist, s.adopted_strategy_id, s.strategy_candidate,
        s.break_even_at_r, s.time_stop_bars, s.trading_style, s.style_timeframe, s.style_atr
      FROM analysis_run r LEFT JOIN signal s ON s.analysis_run_id = r.id
      """;

  private final NamedParameterJdbcTemplate jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc named-parameter JDBC template
   * @param json JSON mapper for the JSONB columns
   */
  public JdbcDecisionRepository(NamedParameterJdbcTemplate jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Stored JSON outlives code: rows written before a number field existed have no value for it.
    // Read those as 0 (the records' documented "none") instead of failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  /** {@inheritDoc} */
  @Override
  public boolean exists(String symbol, Timeframe timeframe, Instant candleOpenTime) {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM analysis_run WHERE symbol = :symbol AND timeframe = :timeframe"
                + " AND candle_open_time = :openTime",
            new MapSqlParameterSource()
                .addValue("symbol", symbol)
                .addValue("timeframe", timeframe.code())
                .addValue("openTime", utc(candleOpenTime)),
            Integer.class);
    return count != null && count > 0;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public Decision save(Decision d) {
    var keys = new GeneratedKeyHolder();
    jdbc.update(INSERT_RUN, runParams(d), keys, new String[] {"id"});
    Number id = keys.getKey();
    if (id == null) {
      throw new IllegalStateException("No id returned for analysis_run");
    }
    if (d.signal() != null) {
      jdbc.update(INSERT_SIGNAL, signalParams(id.longValue(), d));
    }
    log.debug("Stored decision {} for {} {}", id, d.symbol(), d.candleOpenTime());
    return d.withId(id.longValue());
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Decision> findById(long id) {
    List<Decision> rows =
        jdbc.query(SELECT + " WHERE r.id = :id", new MapSqlParameterSource("id", id), this::map);
    return rows.stream().findFirst();
  }

  /** {@inheritDoc} */
  @Override
  public List<Decision> findRecent(
      String symbol, DecisionOutcome outcome, TimeRange range, int limit) {
    return find(symbol, outcome, range, limit, new ArrayList<>());
  }

  /** {@inheritDoc} */
  @Override
  public List<Decision> findRecentReads(
      String symbol, DecisionOutcome outcome, TimeRange range, int limit) {
    // IS DISTINCT FROM also keeps signals, whose skip reason is null.
    return find(
        symbol,
        outcome,
        range,
        limit,
        new ArrayList<>(
            List.of("r.skip_reason IS DISTINCT FROM '" + SkipReason.MARKET_CLOSED.name() + "'")));
  }

  /** The newest decisions that match the filters and the given SQL conditions. */
  private List<Decision> find(
      String symbol, DecisionOutcome outcome, TimeRange range, int limit, List<String> where) {
    var params = new MapSqlParameterSource("limit", limit);
    if (symbol != null) {
      where.add("r.symbol = :symbol");
      params.addValue("symbol", symbol);
    }
    if (outcome != null) {
      where.add("r.outcome = :outcome");
      params.addValue("outcome", outcome.name());
    }
    if (range.from() != null) {
      where.add("r.decided_at >= :from");
      params.addValue("from", utc(range.from()));
    }
    if (range.to() != null) {
      where.add("r.decided_at < :to");
      params.addValue("to", utc(range.to()));
    }
    String sql =
        SELECT
            + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
            + " ORDER BY r.candle_open_time DESC, r.id DESC LIMIT :limit";
    return jdbc.query(sql, params, this::map);
  }

  /** {@inheritDoc} The period is filtered in SQL, so no call of the period is lost to a page. */
  @Override
  public List<Decision> findSince(DecisionOutcome outcome, Instant since, int limit) {
    var params =
        new MapSqlParameterSource("limit", limit)
            .addValue("outcome", outcome.name())
            .addValue("since", utc(since));
    String sql =
        SELECT
            + " WHERE r.outcome = :outcome AND r.decided_at >= :since"
            + " ORDER BY r.candle_open_time DESC, r.id DESC LIMIT :limit";
    return jdbc.query(sql, params, this::map);
  }

  /** {@inheritDoc} */
  @Override
  public List<OutcomeCount> countOutcomes(Instant since) {
    return jdbc.query(
        """
        SELECT symbol, COALESCE(skip_reason, 'SIGNAL') AS result, count(*) AS n,
               round(avg(ai_latency_ms)) AS latency
        FROM analysis_run WHERE decided_at >= :since
        GROUP BY 1, 2 ORDER BY 1, 3 DESC
        """,
        new MapSqlParameterSource("since", utc(since)),
        (rs, row) -> {
          long latency = rs.getLong("latency");
          return new OutcomeCount(
              rs.getString("symbol"),
              rs.getString("result"),
              rs.getLong("n"),
              rs.wasNull() ? null : latency);
        });
  }

  /** {@inheritDoc} */
  @Override
  public List<OutcomeCount> countOutcomes(Instant since, Instant until) {
    return jdbc.query(
        """
        SELECT symbol, COALESCE(skip_reason, 'SIGNAL') AS result, count(*) AS n,
               round(avg(ai_latency_ms)) AS latency
        FROM analysis_run WHERE decided_at >= :since AND decided_at < :until
        GROUP BY 1, 2 ORDER BY 1, 3 DESC
        """,
        new MapSqlParameterSource("since", utc(since)).addValue("until", utc(until)),
        (rs, row) -> {
          long latency = rs.getLong("latency");
          return new OutcomeCount(
              rs.getString("symbol"),
              rs.getString("result"),
              rs.getLong("n"),
              rs.wasNull() ? null : latency);
        });
  }

  /** Binds the analysis_run columns. */
  private MapSqlParameterSource runParams(Decision d) {
    AiCallInfo ai = d.aiCall();
    return new MapSqlParameterSource()
        .addValue("symbol", d.symbol())
        .addValue("timeframe", d.timeframe().code())
        .addValue("candleOpenTime", utc(d.candleOpenTime()))
        .addValue("decidedAt", utc(d.decidedAt()))
        .addValue("closePrice", d.closePrice())
        .addValue("regime", d.regime() == null ? null : d.regime().name(), Types.VARCHAR)
        .addValue("regimeReason", d.regimeReason(), Types.VARCHAR)
        .addValue("indicators", toJson(d.indicators()), Types.VARCHAR)
        .addValue("context", toJson(d.derivatives()), Types.VARCHAR)
        .addValue("outcome", d.outcome().name())
        .addValue(
            "skipReason", d.skipReason() == null ? null : d.skipReason().name(), Types.VARCHAR)
        .addValue("skipDetail", d.skipDetail(), Types.VARCHAR)
        .addValue("judgement", toJson(d.judgement()), Types.VARCHAR)
        .addValue("aiModel", ai == null ? null : ai.model(), Types.VARCHAR)
        .addValue("aiIn", ai == null ? null : (int) ai.inputTokens(), Types.INTEGER)
        .addValue("aiOut", ai == null ? null : (int) ai.outputTokens(), Types.INTEGER)
        .addValue("aiLatency", ai == null ? null : (int) ai.latencyMillis(), Types.INTEGER)
        .addValue("promptVersion", d.promptVersion(), Types.VARCHAR)
        .addValue("bigPicture", toJson(d.bigPicture()), Types.VARCHAR)
        .addValue("priceAction", toJson(d.priceAction()), Types.VARCHAR);
  }

  /** Binds the signal columns. */
  private MapSqlParameterSource signalParams(long runId, Decision d) {
    TradeSignal s = d.signal();
    TradeLevels l = s.levels();
    PositionSize size = s.size();
    StrategyPlan plan = s.strategy();
    TradeHorizon h = s.horizon();
    return new MapSqlParameterSource()
        .addValue("runId", runId)
        .addValue("symbol", d.symbol())
        .addValue("timeframe", d.timeframe().code())
        .addValue("direction", s.direction().name())
        .addValue("setupType", s.setupType().name())
        .addValue("conviction", s.conviction())
        .addValue("entry", l.entry())
        .addValue("stop", l.stop())
        .addValue("t1", l.target1())
        .addValue("t2", l.target2())
        .addValue("t3", l.target3())
        .addValue("risk", l.riskPerUnit())
        .addValue("rr", l.rewardToRisk())
        .addValue("opposing", l.opposingLevel(), Types.NUMERIC)
        .addValue("contracts", size.contracts())
        .addValue("riskAmount", size.riskAmount())
        .addValue("notional", size.notional())
        .addValue("leverage", size.leverage())
        .addValue("capped", size.cappedByLeverage())
        .addValue("equity", s.referenceEquity())
        .addValue("status", s.tracking().status().name())
        .addValue("createdAt", utc(d.decidedAt()))
        .addValue(
            "checklistScore", s.checklist() == null ? null : s.checklist().score(), Types.SMALLINT)
        .addValue("checklist", toJson(s.checklist()), Types.VARCHAR)
        .addValue("adoptedId", plan == null ? null : plan.adoptedStrategyId(), Types.BIGINT)
        .addValue("candidate", plan == null ? null : plan.candidateId(), Types.VARCHAR)
        .addValue("breakEvenAtR", plan == null ? null : plan.breakEvenAtR(), Types.NUMERIC)
        .addValue("timeStopBars", plan == null ? null : plan.timeStopBars(), Types.INTEGER)
        .addValue("tradingStyle", h == null ? null : h.style().name(), Types.VARCHAR)
        .addValue("styleTimeframe", h == null ? null : h.timeframe().code(), Types.VARCHAR)
        .addValue("styleAtr", h == null ? null : h.atr(), Types.NUMERIC);
  }

  /** Reads the trade type of a signal row (ADR-0114), or {@code null} on older rows. */
  private static TradeHorizon horizon(ResultSet rs) throws SQLException {
    String style = rs.getString("trading_style");
    String timeframe = rs.getString("style_timeframe");
    if (style == null || timeframe == null) {
      return null;
    }
    return new TradeHorizon(
        TradingStyle.valueOf(style), Timeframe.fromCode(timeframe), rs.getBigDecimal("style_atr"));
  }

  /** Reads the adopted strategy of a signal row, or {@code null} for the style's own rules. */
  private static StrategyPlan strategyPlan(ResultSet rs) throws SQLException {
    long id = rs.getLong("adopted_strategy_id");
    if (rs.wasNull()) {
      return null;
    }
    return new StrategyPlan(
        id,
        rs.getString("strategy_candidate"),
        rs.getBigDecimal("break_even_at_r"),
        rs.getInt("time_stop_bars"));
  }

  /** Maps one joined row to a decision. */
  private Decision map(ResultSet rs, int rowNum) throws SQLException {
    String outcome = rs.getString("outcome");
    String regime = rs.getString("regime");
    String skip = rs.getString("skip_reason");
    String model = rs.getString("ai_model");
    AiCallInfo ai =
        model == null
            ? null
            : new AiCallInfo(
                model,
                rs.getLong("ai_input_tokens"),
                rs.getLong("ai_output_tokens"),
                rs.getLong("ai_latency_ms"));
    TradeSignal signal = null;
    if (rs.getString("direction") != null) {
      signal =
          new TradeSignal(
              Direction.valueOf(rs.getString("direction")),
              SetupType.valueOf(rs.getString("setup_type")),
              rs.getInt("conviction"),
              new TradeLevels(
                  rs.getBigDecimal("entry_price"),
                  rs.getBigDecimal("stop_price"),
                  rs.getBigDecimal("target1_price"),
                  rs.getBigDecimal("target2_price"),
                  rs.getBigDecimal("target3_price"),
                  rs.getBigDecimal("risk_per_unit"),
                  rs.getBigDecimal("reward_to_risk"),
                  rs.getBigDecimal("opposing_level")),
              new PositionSize(
                  rs.getLong("size_contracts"),
                  rs.getBigDecimal("risk_amount"),
                  rs.getBigDecimal("notional"),
                  rs.getBigDecimal("leverage"),
                  rs.getBoolean("capped_by_leverage")),
              rs.getBigDecimal("reference_equity"),
              new SignalTracking(
                  SignalStatus.valueOf(rs.getString("status")),
                  rs.getInt("best_target"),
                  instant(rs, "activated_at"),
                  instant(rs, "closed_at"),
                  rs.getBigDecimal("exit_price"),
                  rs.getBigDecimal("result_r"),
                  rs.getBigDecimal("max_favourable_r"),
                  rs.getBigDecimal("max_adverse_r")),
              fromJson(rs.getString("checklist"), Checklist.class),
              strategyPlan(rs),
              horizon(rs));
    }
    return new Decision(
        rs.getLong("id"),
        rs.getString("symbol"),
        Timeframe.fromCode(rs.getString("timeframe")),
        rs.getObject("candle_open_time", OffsetDateTime.class).toInstant(),
        rs.getObject("decided_at", OffsetDateTime.class).toInstant(),
        rs.getBigDecimal("close_price"),
        regime == null ? null : MarketRegime.valueOf(regime),
        rs.getString("regime_reason"),
        fromJson(rs.getString("indicators"), IndicatorSnapshot.class),
        fromJson(rs.getString("market_context"), DerivativesStats.class),
        DecisionOutcome.valueOf(outcome),
        skip == null ? null : SkipReason.valueOf(skip),
        rs.getString("skip_detail"),
        fromJson(rs.getString("ai_judgement"), SetupJudgement.class),
        ai,
        rs.getString("prompt_version"),
        signal,
        fromJson(rs.getString("big_picture"), BigPicture.class),
        fromJson(rs.getString("price_action"), PriceActionSnapshot.class));
  }

  /** {@inheritDoc} */
  @Override
  public void attachNews(long decisionId, MarketNews news) {
    jdbc.update(
        "UPDATE analysis_run SET news = CAST(:news AS JSONB) WHERE id = :id",
        new MapSqlParameterSource("id", decisionId).addValue("news", toJson(news)));
  }

  /** {@inheritDoc} */
  @Override
  public Optional<MarketNews> findNews(long decisionId) {
    List<String> rows =
        jdbc.query(
            "SELECT news::text AS news FROM analysis_run WHERE id = :id AND news IS NOT NULL",
            new MapSqlParameterSource("id", decisionId),
            (rs, n) -> rs.getString("news"));
    return rows.stream().findFirst().map(text -> fromJson(text, MarketNews.class));
  }

  /** {@inheritDoc} */
  @Override
  public void attachFacts(long decisionId, SetupRequest facts) {
    try {
      jdbc.update(
          "INSERT INTO ai_read_facts (analysis_run_id, facts) VALUES (:id, CAST(:facts AS JSONB))",
          new MapSqlParameterSource("id", decisionId).addValue("facts", toJson(facts)));
    } catch (RuntimeException e) {
      log.warn("The facts of decision {} were not kept for later tests", decisionId, e);
    }
  }

  /** {@inheritDoc} */
  @Override
  public void attachReplay(long decisionId, SetupReplay replay) {
    try {
      jdbc.update(
          "INSERT INTO ai_read_replay (analysis_run_id, envelope, sha256) VALUES (:id, :body, :digest)",
          new MapSqlParameterSource("id", decisionId)
              .addValue("body", replay.envelope())
              .addValue("digest", replay.checksum()));
    } catch (RuntimeException ignored) {
      // JDBC exceptions may contain private bind values.
      log.warn("No setup replay stored for decision {}", decisionId);
    }
  }

  /** {@inheritDoc} */
  @Override
  public Optional<SetupRequest> findFacts(long decisionId) {
    return jdbc
        .query(
            "SELECT facts::text AS facts FROM ai_read_facts WHERE analysis_run_id = :id",
            new MapSqlParameterSource("id", decisionId),
            (rs, n) -> fromJson(rs.getString("facts"), SetupRequest.class))
        .stream()
        .findFirst();
  }

  /** Reads a nullable TIMESTAMPTZ column as an instant. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Serialises a value for a JSONB column; {@code null} stays SQL NULL. */
  private String toJson(Object value) {
    return value == null ? null : json.writeValueAsString(value);
  }

  /** Reads a JSONB column; SQL NULL stays {@code null}. */
  private <T> T fromJson(String text, Class<T> type) {
    return text == null ? null : json.readValue(text, type);
  }

  /** Converts an instant for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
