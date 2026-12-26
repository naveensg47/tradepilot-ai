package ai.tradepilot.signal.basis;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.signal.basis.StrategyBasis.Origin;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Works out what signals were based on (ADR-0129), in one query for a whole list. Everything it
 * needs was stored with the trade already: the setup type, the adopted strategy, the waiting plan
 * that fired and the AI's words. So trades made before this existed get their strategy too.
 */
@Repository
public class StrategyBasisReader {

  private final JdbcClient jdbc;

  /**
   * @param jdbc database access
   */
  public StrategyBasisReader(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * The basis of the signals behind some decisions.
   *
   * @param decisionIds decision (analysis run) ids
   * @return by decision id; decisions without a signal are left out
   */
  public Map<Long, StrategyBasis> byDecision(Collection<Long> decisionIds) {
    if (decisionIds.isEmpty()) {
      return Map.of();
    }
    Map<Long, StrategyBasis> found = new HashMap<>();
    jdbc.sql(
            """
            SELECT s.analysis_run_id, s.setup_type, a.strategy ->> 'family' AS family,
              a.style, COALESCE(a.playbook_id, a.candidate_id) AS strategy_key,
              s.adopted_strategy_id IS NOT NULL AS adopted, r.id IS NOT NULL AS planned,
              r.re_entry_of_trade IS NOT NULL AS re_entry,
              COALESCE(d.ai_judgement ->> 'summary', d.ai_judgement ->> 'reasoning') AS reason
            FROM signal s
            JOIN analysis_run d ON d.id = s.analysis_run_id
            LEFT JOIN adopted_strategy a ON a.id = s.adopted_strategy_id
            LEFT JOIN ready_trade r ON r.fired_decision_id = s.analysis_run_id
            WHERE s.analysis_run_id IN (:ids)
            """)
        .param("ids", List.copyOf(decisionIds))
        .query(rs -> {
          StrategyBasis basis = basis(rs);
          if (basis != null) {
            found.put(rs.getLong("analysis_run_id"), basis);
          }
        });
    return found;
  }

  /** Maps one row. An adopted strategy whose kind is not stored falls back to its setup type. */
  private static StrategyBasis basis(ResultSet rs) throws SQLException {
    String reason = rs.getString("reason");
    SetupType type = SetupType.valueOf(rs.getString("setup_type"));
    if (rs.getBoolean("adopted")) {
      String family = rs.getString("family");
      return family == null
          ? StrategyBasis.of(type, Origin.ADOPTED, reason)
          : StrategyBasis.adopted(
              StrategyNickname.of(
                  TradingStyle.valueOf(rs.getString("style")), rs.getString("strategy_key")),
              SetupFamily.valueOf(family),
              reason);
    }
    if (type.byFixedRule()) {
      return StrategyBasis.of(type, Origin.FIXED_RULE, reason);
    }
    Origin origin =
        rs.getBoolean("re_entry")
            ? Origin.RE_ENTRY
            : rs.getBoolean("planned") ? Origin.AI_PLAN : Origin.AI_READ;
    return StrategyBasis.of(type, origin, reason);
  }
}
