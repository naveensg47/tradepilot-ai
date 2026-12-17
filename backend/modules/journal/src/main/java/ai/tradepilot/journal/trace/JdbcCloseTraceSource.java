package ai.tradepilot.journal.trace;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link CloseTraceSource}. Reads {@code analysis_run}, {@code
 * ready_trade}, {@code pre_trade_check} and {@code trade} with plain SQL and writes nothing.
 */
@Repository
public class JdbcCloseTraceSource implements CloseTraceSource {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcCloseTraceSource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<CloseRow> closes(String symbol, Instant since, int limit) {
    String sql =
        "SELECT id, symbol, timeframe, candle_open_time, decided_at, outcome, skip_reason,"
            + " skip_detail, ai_latency_ms FROM analysis_run a WHERE decided_at >= :since"
            + (symbol == null ? "" : " AND symbol = :symbol")
            + " AND NOT EXISTS (SELECT 1 FROM ready_trade r WHERE r.fired_decision_id = a.id)"
            + " ORDER BY candle_open_time DESC, id DESC LIMIT :limit";
    var statement =
        jdbc.sql(sql).param("since", since.atOffset(ZoneOffset.UTC)).param("limit", limit);
    if (symbol != null) {
      statement = statement.param("symbol", symbol);
    }
    return statement
        .query((rs, n) -> {
          Integer latency = rs.getObject("ai_latency_ms", Integer.class);
          return new CloseRow(
              rs.getLong("id"),
              rs.getString("symbol"),
              rs.getString("timeframe"),
              instant(rs, "candle_open_time"),
              instant(rs, "decided_at"),
              rs.getString("outcome"),
              rs.getString("skip_reason"),
              rs.getString("skip_detail"),
              latency);
        })
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<IdeaRow> ideas(Collection<Long> decisionIds) {
    if (decisionIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            "SELECT id, source_decision_id, status, closed_detail, closed_at, fired_decision_id"
                + " FROM ready_trade WHERE source_decision_id IN (:ids)"
                + " AND re_entry_of_trade IS NULL ORDER BY id")
        .param("ids", List.copyOf(decisionIds))
        .query((rs, n) -> {
          Long firedId = rs.getObject("fired_decision_id", Long.class);
          return new IdeaRow(
              rs.getLong("id"),
              rs.getLong("source_decision_id"),
              rs.getString("status"),
              rs.getString("closed_detail"),
              instant(rs, "closed_at"),
              firedId);
        })
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Map<Long, FiredRow> fired(Collection<Long> decisionIds) {
    Map<Long, FiredRow> out = new HashMap<>();
    if (decisionIds.isEmpty()) {
      return out;
    }
    jdbc.sql("SELECT id, outcome, skip_reason, decided_at FROM analysis_run WHERE id IN (:ids)")
        .param("ids", List.copyOf(decisionIds))
        .query((rs, n) ->
            new FiredRow(
                rs.getLong("id"),
                rs.getString("outcome"),
                rs.getString("skip_reason"),
                instant(rs, "decided_at")))
        .list()
        .forEach(row -> out.put(row.id(), row));
    return out;
  }

  /** {@inheritDoc} The newest check of each decision. */
  @Override
  public Map<Long, CheckRow> checks(UUID userId, Collection<Long> decisionIds) {
    Map<Long, CheckRow> out = new HashMap<>();
    if (decisionIds.isEmpty()) {
      return out;
    }
    jdbc.sql(
            """
            SELECT DISTINCT ON (c.decision_id) c.decision_id, c.allowed, c.trading_mode,
                   c.checked_at,
                   (SELECT string_agg(v->>'code', ',') FROM jsonb_array_elements(c.vetoes) v)
                     AS codes
              FROM pre_trade_check c
             WHERE c.user_id = :user AND c.decision_id IN (:ids)
             ORDER BY c.decision_id, c.checked_at DESC, c.id DESC
            """)
        .param("user", userId)
        .param("ids", List.copyOf(decisionIds))
        .query((rs, n) -> {
          String codes = rs.getString("codes");
          return new CheckRow(
              rs.getLong("decision_id"),
              rs.getBoolean("allowed"),
              codes == null ? "" : codes,
              rs.getString("trading_mode"),
              instant(rs, "checked_at"));
        })
        .list()
        .forEach(row -> out.put(row.decisionId(), row));
    return out;
  }

  /** {@inheritDoc} The newest order of each decision. */
  @Override
  public Map<Long, TradeRow> trades(UUID userId, Collection<Long> decisionIds) {
    Map<Long, TradeRow> out = new HashMap<>();
    if (decisionIds.isEmpty()) {
      return out;
    }
    jdbc.sql(
            """
            SELECT DISTINCT ON (decision_id) decision_id, status, filled_contracts, created_at,
                   opened_at, note
              FROM trade WHERE user_id = :user AND decision_id IN (:ids)
             ORDER BY decision_id, created_at DESC, id DESC
            """)
        .param("user", userId)
        .param("ids", List.copyOf(decisionIds))
        .query((rs, n) ->
            new TradeRow(
                rs.getLong("decision_id"),
                rs.getString("status"),
                rs.getLong("filled_contracts"),
                instant(rs, "created_at"),
                instant(rs, "opened_at"),
                rs.getString("note")))
        .list()
        .forEach(row -> out.put(row.decisionId(), row));
    return out;
  }

  /** Reads a nullable timestamp. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
    return t == null ? null : t.toInstant();
  }
}
