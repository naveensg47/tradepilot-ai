package ai.tradepilot.backtest.research.search;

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

/** {@link StrategySearchRepository} over the {@code strategy_search} table. */
@Repository
public class JdbcStrategySearchRepository implements StrategySearchRepository {

  private static final String SUMMARY_COLUMNS =
      "id, user_id, status, request, progress, error, started_at, finished_at";

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the JSONB columns
   */
  public JdbcStrategySearchRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Stored JSON outlives code: rows written before a number field existed have no value for it.
    // Read those as 0 (the records' documented "none") instead of failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  @Override
  public long create(UUID userId, SearchRequest request, Instant startedAt) {
    return jdbc.sql(
            "INSERT INTO strategy_search (user_id, status, request, started_at)"
                + " VALUES (:user, 'RUNNING', CAST(:request AS JSONB), :started) RETURNING id")
        .param("user", userId)
        .param("request", json.writeValueAsString(request))
        .param("started", utc(startedAt))
        .query(Long.class)
        .single();
  }

  @Override
  public void progress(long id, String progress) {
    jdbc.sql("UPDATE strategy_search SET progress = :p WHERE id = :id AND status = 'RUNNING'")
        .param("p", progress)
        .param("id", id)
        .update();
  }

  @Override
  public void finish(long id, SearchResult result, Instant finishedAt) {
    jdbc.sql(
            "UPDATE strategy_search SET status = 'DONE', result = CAST(:r AS JSONB), progress ="
                + " NULL, finished_at = :at WHERE id = :id")
        .param("r", json.writeValueAsString(result))
        .param("at", utc(finishedAt))
        .param("id", id)
        .update();
  }

  @Override
  public void fail(long id, String error, Instant finishedAt) {
    jdbc.sql(
            "UPDATE strategy_search SET status = 'FAILED', error = :e, finished_at = :at"
                + " WHERE id = :id")
        .param("e", error)
        .param("at", utc(finishedAt))
        .param("id", id)
        .update();
  }

  @Override
  public int failRunning(Instant finishedAt) {
    return jdbc.sql(
            "UPDATE strategy_search SET status = 'FAILED', error = 'Stopped by an app restart.',"
                + " finished_at = :at WHERE status = 'RUNNING'")
        .param("at", utc(finishedAt))
        .update();
  }

  @Override
  public Optional<StrategySearchRun> find(UUID userId, long id) {
    return jdbc.sql(
            "SELECT "
                + SUMMARY_COLUMNS
                + ", result FROM strategy_search"
                + " WHERE id = :id AND user_id = :user")
        .param("id", id)
        .param("user", userId)
        .query((rs, row) -> map(rs, true))
        .optional();
  }

  @Override
  public Optional<StrategySearchRun> newestDone() {
    return jdbc.sql(
            "SELECT "
                + SUMMARY_COLUMNS
                + ", result FROM strategy_search WHERE status = 'DONE'"
                + " ORDER BY started_at DESC, id DESC LIMIT 1")
        .query((rs, row) -> map(rs, true))
        .optional();
  }

  @Override
  public List<StrategySearchRun> recent(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT "
                + SUMMARY_COLUMNS
                + " FROM strategy_search WHERE user_id = :user"
                + " ORDER BY started_at DESC, id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, row) -> map(rs, false))
        .list();
  }

  @Override
  public int prune(UUID userId, int keep) {
    return jdbc.sql(
            "DELETE FROM strategy_search WHERE user_id = :user AND status <> 'RUNNING' AND id NOT"
                + " IN (SELECT id FROM strategy_search WHERE user_id = :user ORDER BY started_at"
                + " DESC, id DESC LIMIT :keep)")
        .param("user", userId)
        .param("keep", keep)
        .update();
  }

  /** Maps one row; the large result column only when it was selected. */
  private StrategySearchRun map(ResultSet rs, boolean withResult) throws SQLException {
    String result = withResult ? rs.getString("result") : null;
    OffsetDateTime finished = rs.getObject("finished_at", OffsetDateTime.class);
    return new StrategySearchRun(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        SearchStatus.valueOf(rs.getString("status")),
        json.readValue(rs.getString("request"), SearchRequest.class),
        rs.getString("progress"),
        result == null ? null : json.readValue(result, SearchResult.class),
        rs.getString("error"),
        rs.getObject("started_at", OffsetDateTime.class).toInstant(),
        finished == null ? null : finished.toInstant());
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
