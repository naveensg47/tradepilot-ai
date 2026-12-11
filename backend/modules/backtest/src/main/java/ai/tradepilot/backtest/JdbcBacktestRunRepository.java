package ai.tradepilot.backtest;

import ai.tradepilot.backtest.engine.BacktestMetrics;
import ai.tradepilot.backtest.engine.BacktestResult;
import ai.tradepilot.backtest.strategy.StrategyOverrides;
import ai.tradepilot.common.domain.Timeframe;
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
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@link BacktestRunRepository} over the {@code backtest_run} table. */
@Repository
public class JdbcBacktestRunRepository implements BacktestRunRepository {

  private static final String SUMMARY_COLUMNS =
      "id, user_id, strategy_version_id, symbol, timeframe, source, range_from, range_to,"
          + " starting_equity, overrides, metrics, duration_ms, created_at";

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the JSONB columns
   */
  public JdbcBacktestRunRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Stored JSON outlives code: rows written before a number field existed have no value for it.
    // Read those as 0 (the records' documented "none") instead of failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  @Override
  public BacktestRun save(BacktestRun run) {
    long id =
        jdbc.sql(
                "INSERT INTO backtest_run (user_id, strategy_version_id, symbol, timeframe, source,"
                    + " range_from, range_to, starting_equity, overrides, metrics, result,"
                    + " duration_ms, created_at) VALUES (:user, :version, :symbol, :timeframe,"
                    + " :source, :from, :to, :equity, CAST(:overrides AS JSONB),"
                    + " CAST(:metrics AS JSONB), CAST(:result AS JSONB), :duration, :created)"
                    + " RETURNING id")
            .param("user", run.userId())
            .param("version", run.strategyVersionId())
            .param("symbol", run.symbol())
            .param("timeframe", run.timeframe().code())
            .param("source", run.source().name())
            .param("from", utc(run.from()))
            .param("to", utc(run.to()))
            .param("equity", run.startingEquity())
            .param("overrides", run.overrides() == null ? null : toJson(run.overrides()))
            .param("metrics", toJson(run.metrics()))
            .param("result", toJson(run.result()))
            .param("duration", run.durationMs())
            .param("created", utc(run.createdAt()))
            .query(Long.class)
            .single();
    return run.withId(id);
  }

  @Override
  public Optional<BacktestRun> find(UUID userId, long id) {
    return jdbc.sql(
            "SELECT "
                + SUMMARY_COLUMNS
                + ", result FROM backtest_run"
                + " WHERE id = :id AND user_id = :user")
        .param("id", id)
        .param("user", userId)
        .query((rs, row) -> map(rs, true))
        .optional();
  }

  @Override
  public List<BacktestRun> recent(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT "
                + SUMMARY_COLUMNS
                + " FROM backtest_run WHERE user_id = :user"
                + " ORDER BY created_at DESC, id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, row) -> map(rs, false))
        .list();
  }

  @Override
  public int prune(UUID userId, int keep) {
    return jdbc.sql(
            "DELETE FROM backtest_run WHERE user_id = :user AND id NOT IN (SELECT id FROM"
                + " backtest_run WHERE user_id = :user ORDER BY created_at DESC, id DESC"
                + " LIMIT :keep)")
        .param("user", userId)
        .param("keep", keep)
        .update();
  }

  /** Maps one row; the large result column only when it was selected. */
  private BacktestRun map(ResultSet rs, boolean withResult) throws SQLException {
    String overrides = rs.getString("overrides");
    return new BacktestRun(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        rs.getLong("strategy_version_id"),
        rs.getString("symbol"),
        Timeframe.fromCode(rs.getString("timeframe")),
        BacktestSource.valueOf(rs.getString("source")),
        instant(rs, "range_from"),
        instant(rs, "range_to"),
        rs.getBigDecimal("starting_equity"),
        overrides == null ? null : json.readValue(overrides, StrategyOverrides.class),
        json.readValue(rs.getString("metrics"), BacktestMetrics.class),
        withResult ? json.readValue(rs.getString("result"), BacktestResult.class) : null,
        rs.getLong("duration_ms"),
        instant(rs, "created_at"));
  }

  /** Writes a JSONB value. */
  private String toJson(Object value) {
    return json.writeValueAsString(value);
  }

  /** Reads a TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }

  /** Converts an instant for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
