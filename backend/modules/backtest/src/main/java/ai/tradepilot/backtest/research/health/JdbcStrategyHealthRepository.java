package ai.tradepilot.backtest.research.health;

import ai.tradepilot.common.domain.TradingStyle;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@link StrategyHealthRepository} over the {@code strategy_health} table (ADR-0067). */
@Repository
public class JdbcStrategyHealthRepository implements StrategyHealthRepository {

  private static final String COLUMNS =
      "h.id, h.adopted_strategy_id, h.symbol, h.style, h.checked_at, h.status, h.action, h.report,"
          + " h.replacement_id, h.search_id";

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the report column
   */
  public JdbcStrategyHealthRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Stored JSON outlives code: read a missing number as 0 rather than failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  @Override
  public long save(UUID userId, StrategyHealth check) {
    return jdbc.sql(
            "INSERT INTO strategy_health (user_id, adopted_strategy_id, symbol, style, checked_at,"
                + " status, action, report, replacement_id, search_id) VALUES (:user, :adopted,"
                + " :symbol, :style, :at, :status, :action, CAST(:report AS JSONB), :replacement,"
                + " :search) RETURNING id")
        .param("user", userId)
        .param("adopted", check.adoptedStrategyId())
        .param("symbol", check.symbol())
        .param("style", check.style().name())
        .param("at", check.checkedAt().atOffset(ZoneOffset.UTC))
        .param("status", check.status().name())
        .param("action", check.action().name())
        .param("report", json.writeValueAsString(check.report()))
        .param("replacement", check.replacementId())
        .param("search", check.searchId())
        .query(Long.class)
        .single();
  }

  @Override
  public List<StrategyHealth> latestOfActive(UUID userId) {
    return jdbc.sql(
            "SELECT DISTINCT ON (h.adopted_strategy_id) "
                + COLUMNS
                + " FROM strategy_health h JOIN adopted_strategy a ON a.id = h.adopted_strategy_id"
                + " WHERE h.user_id = :user AND a.retired_at IS NULL"
                + " ORDER BY h.adopted_strategy_id, h.checked_at DESC, h.id DESC")
        .param("user", userId)
        .query((rs, row) -> map(rs))
        .list();
  }

  @Override
  public List<StrategyHealth> recentActions(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM strategy_health h WHERE h.user_id = :user AND h.action <> 'NONE'"
                + " ORDER BY h.checked_at DESC, h.id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, row) -> map(rs))
        .list();
  }

  /** Reads one row. */
  private StrategyHealth map(ResultSet rs) throws SQLException {
    return new StrategyHealth(
        rs.getLong("id"),
        rs.getLong("adopted_strategy_id"),
        rs.getString("symbol"),
        TradingStyle.valueOf(rs.getString("style")),
        rs.getObject("checked_at", OffsetDateTime.class).toInstant(),
        HealthStatus.valueOf(rs.getString("status")),
        HealthAction.valueOf(rs.getString("action")),
        json.readValue(rs.getString("report"), HealthReport.class),
        rs.getObject("replacement_id", Long.class),
        rs.getObject("search_id", Long.class));
  }
}
