package ai.tradepilot.execution.precheck;

import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.Veto;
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
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * PostgreSQL implementation of {@link PreTradeCheckRepository} on table {@code pre_trade_check}.
 * Why the table exists is documented on {@link PreTradeCheck}.
 */
@Repository
public class JdbcPreTradeCheckRepository implements PreTradeCheckRepository {

  private static final TypeReference<List<Veto>> VETOES = new TypeReference<>() {};

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc client bound to the application data source
   * @param json mapper for the vetoes column
   */
  public JdbcPreTradeCheckRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Long> save(PreTradeCheck c) {
    return jdbc.sql(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (:decision, :user, :allowed,"
                + " :state, CAST(:vetoes AS JSONB), :risk, :at, :mode)"
                + " ON CONFLICT (decision_id, user_id) DO NOTHING RETURNING id")
        .param("decision", c.decisionId())
        .param("user", c.userId())
        .param("allowed", c.allowed())
        .param("state", c.state().name())
        .param("vetoes", json.writeValueAsString(c.vetoes()))
        .param("risk", c.allowedRiskPct())
        .param("at", c.checkedAt().atOffset(ZoneOffset.UTC))
        .param("mode", c.tradingMode().name())
        .query(Long.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<PreTradeCheck> recent(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT c.*, s.symbol, s.direction, s.checklist_score FROM pre_trade_check c"
                + " JOIN signal s ON s.analysis_run_id = c.decision_id"
                + " WHERE c.user_id = :user ORDER BY c.checked_at DESC, c.id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query(this::map)
        .list();
  }

  /** Maps one joined row. */
  private PreTradeCheck map(ResultSet rs, int rowNum) throws SQLException {
    int score = rs.getInt("checklist_score");
    return new PreTradeCheck(
        rs.getLong("id"),
        rs.getLong("decision_id"),
        rs.getObject("user_id", UUID.class),
        rs.getString("symbol"),
        rs.getString("direction"),
        rs.wasNull() ? null : score,
        rs.getBoolean("allowed"),
        DisciplineState.valueOf(rs.getString("state")),
        json.readValue(rs.getString("vetoes"), VETOES),
        rs.getBigDecimal("allowed_risk_pct"),
        instant(rs.getObject("checked_at", OffsetDateTime.class)),
        TradingMode.valueOf(rs.getString("trading_mode")));
  }

  /** Converts a TIMESTAMPTZ value. */
  private static Instant instant(OffsetDateTime value) {
    return value.toInstant();
  }
}
