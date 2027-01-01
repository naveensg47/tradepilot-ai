package ai.tradepilot.execution.precheck;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.Veto;
import ai.tradepilot.risk.quality.SetupGrade;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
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
    // Stored JSON outlives code: rows written before a number field existed have no value for it.
    // Read those as 0 (the records' documented "none") instead of failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Long> save(PreTradeCheck c) {
    return jdbc.sql(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode, setup_grade, results_share) VALUES (:decision,"
                + " :user, :allowed, :state, CAST(:vetoes AS JSONB), :risk, :at, :mode, :grade, :share)"
                + " ON CONFLICT (decision_id, user_id) DO NOTHING RETURNING id")
        .param("decision", c.decisionId())
        .param("user", c.userId())
        .param("allowed", c.allowed())
        .param("state", c.state().name())
        .param("vetoes", json.writeValueAsString(c.vetoes()))
        .param("risk", c.allowedRiskPct())
        .param("at", c.checkedAt().atOffset(ZoneOffset.UTC))
        .param("mode", c.tradingMode().name())
        .param("grade", storedGrade(c.setupGrade()))
        .param("share", c.resultsShare())
        .query(Long.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<PreTradeCheck> recent(UUID userId, TimeRange range, int limit) {
    Map<String, Object> params = new HashMap<>(Map.of("user", userId, "limit", limit));
    String inRange = "";
    if (range.from() != null) {
      inRange += " AND c.checked_at >= :from";
      params.put("from", range.from().atOffset(ZoneOffset.UTC));
    }
    if (range.to() != null) {
      inRange += " AND c.checked_at < :to";
      params.put("to", range.to().atOffset(ZoneOffset.UTC));
    }
    return jdbc.sql(
            "SELECT c.*, s.symbol, s.direction, s.checklist_score FROM pre_trade_check c"
                + " JOIN signal s ON s.analysis_run_id = c.decision_id"
                + " WHERE c.user_id = :user"
                + inRange
                + " ORDER BY c.checked_at DESC, c.id DESC LIMIT :limit")
        .params(params)
        .query(this::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Map<Long, PreTradeCheck> byDecisions(UUID userId, Collection<Long> decisionIds) {
    Map<Long, PreTradeCheck> out = new HashMap<>();
    if (decisionIds.isEmpty()) {
      return out;
    }
    jdbc.sql(
            "SELECT c.*, s.symbol, s.direction, s.checklist_score FROM pre_trade_check c"
                + " JOIN signal s ON s.analysis_run_id = c.decision_id"
                + " WHERE c.user_id = :user AND c.decision_id IN (:decisions)")
        .param("user", userId)
        .param("decisions", List.copyOf(decisionIds))
        .query(this::map)
        .list()
        .forEach(c -> out.put(c.decisionId(), c));
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public Map<String, Long> countResults(UUID userId, Instant since) {
    Map<String, Long> counts = new LinkedHashMap<>();
    jdbc.sql(
            """
            SELECT 'ALLOWED' AS code, count(*) AS n FROM pre_trade_check
              WHERE user_id = :user AND checked_at >= :since AND allowed
            UNION ALL
            SELECT v->>'code', count(*) FROM pre_trade_check, jsonb_array_elements(vetoes) v
              WHERE user_id = :user AND checked_at >= :since
              GROUP BY 1
            ORDER BY 2 DESC
            """)
        .param("user", userId)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query((rs, row) -> counts.put(rs.getString("code"), rs.getLong("n")))
        .list();
    counts.values().removeIf(n -> n == 0);
    return counts;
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
        TradingMode.valueOf(rs.getString("trading_mode")),
        grade(rs.getString("setup_grade")),
        rs.getBigDecimal("results_share"));
  }

  /** {@inheritDoc} */
  @Override
  public Optional<SetupGrade> gradeOf(long checkId) {
    return jdbc.sql("SELECT setup_grade FROM pre_trade_check WHERE id = :id")
        .param("id", checkId)
        .query((rs, n) -> Optional.ofNullable(grade(rs.getString("setup_grade"))))
        .optional()
        .flatMap(g -> g);
  }

  /**
   * The grade as stored. {@link SetupGrade#UNGRADED} is stored as NULL: the V35 check constraint
   * allows only A_PLUS and STANDARD, and NULL already means "no grade to show", which is the truth
   * when grading was off (IR-08). Widening the constraint can follow once the open migration
   * numbers settle (see docs/development-tracker.md).
   *
   * @param grade the grade the size came from, may be {@code null}
   * @return the column value, or {@code null}
   */
  static String storedGrade(SetupGrade grade) {
    return grade == null || grade == SetupGrade.UNGRADED ? null : grade.name();
  }

  /** Reads a stored grade; {@code null} for checks made before ADR-0064 or an unknown name. */
  private static SetupGrade grade(String stored) {
    if (stored == null) {
      return null;
    }
    try {
      return SetupGrade.valueOf(stored);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  /** Converts a TIMESTAMPTZ value. */
  private static Instant instant(OffsetDateTime value) {
    return value.toInstant();
  }
}
