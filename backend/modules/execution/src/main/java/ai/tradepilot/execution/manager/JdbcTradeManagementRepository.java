package ai.tradepilot.execution.manager;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.trade.ExitReason;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link TradeManagementRepository} on table {@code trade_management}.
 * Why the table exists is documented on {@link TradeManagement}.
 */
@Repository
public class JdbcTradeManagementRepository implements TradeManagementRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeManagementRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<TradeManagement> find(long tradeId) {
    return jdbc.sql("SELECT * FROM trade_management WHERE trade_id = :id")
        .param("id", tradeId)
        .query(JdbcTradeManagementRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(TradeManagement m) {
    jdbc.sql(
            "INSERT INTO trade_management (trade_id, timeframe, target1_price, atr, exit_plan, stage,"
                + " stop_now, open_contracts, best_price, partial_contracts, target1_hit_at,"
                + " time_stop_at, pending_client_id, pending_kind, pending_since, exit_reason,"
                + " exit_attempts, updated_at, target2_price, target2_hit_at,"
                + " runner_since, runner_target)"
                + " VALUES (:id, :tf, :t1, :atr, :plan, :stage, :stop, :open, :best, :partial, :hit,"
                + " :timeStop, :pending, :kind, :since, :reason, :attempts, :updated, :t2, :hit2,"
                + " :runnerSince, :runnerTarget)"
                + " ON CONFLICT (trade_id) DO UPDATE SET stage = EXCLUDED.stage,"
                + " timeframe = EXCLUDED.timeframe, atr = EXCLUDED.atr,"
                + " runner_since = EXCLUDED.runner_since,"
                + " runner_target = EXCLUDED.runner_target,"
                + " stop_now = EXCLUDED.stop_now, open_contracts = EXCLUDED.open_contracts,"
                + " best_price = EXCLUDED.best_price,"
                + " partial_contracts = EXCLUDED.partial_contracts,"
                + " target1_hit_at = EXCLUDED.target1_hit_at,"
                + " target2_hit_at = EXCLUDED.target2_hit_at,"
                + " pending_client_id = EXCLUDED.pending_client_id,"
                + " pending_kind = EXCLUDED.pending_kind, pending_since = EXCLUDED.pending_since,"
                + " exit_reason = EXCLUDED.exit_reason, exit_attempts = EXCLUDED.exit_attempts,"
                + " updated_at = EXCLUDED.updated_at")
        .param("id", m.tradeId())
        .param("tf", m.timeframe().code())
        .param("t1", m.target1())
        .param("atr", m.atr())
        .param("plan", m.plan().name())
        .param("stage", m.stage().name())
        .param("stop", m.stopNow())
        .param("open", m.openContracts())
        .param("best", m.bestPrice())
        .param("partial", m.partialContracts())
        .param("hit", utc(m.target1HitAt()))
        .param("timeStop", utc(m.timeStopAt()))
        .param("pending", m.pendingClientId())
        .param("kind", m.pendingKind() == null ? null : m.pendingKind().name())
        .param("since", utc(m.pendingSince()))
        .param("reason", m.exitReason() == null ? null : m.exitReason().name())
        .param("attempts", m.exitAttempts())
        .param("updated", utc(m.updatedAt()))
        .param("t2", m.target2())
        .param("hit2", utc(m.target2HitAt()))
        .param("runnerSince", utc(m.runnerSince()))
        .param("runnerTarget", m.runnerTarget())
        .update();
  }

  /**
   * {@inheritDoc} The ATR is the {@code atr14} the AI was shown for the signal candle; an adopted
   * strategy's exit rules come from the signal (ADR-0031). A trade with a type (scalp, intraday or
   * swing, ADR-0114) is managed on its type's chart and that chart's ATR, so its trailing stop and
   * time stop fit how long it is meant to be held.
   */
  @Override
  public Optional<PlanSeed> seed(long decisionId) {
    return jdbc.sql(
            "SELECT COALESCE(s.style_timeframe, s.timeframe) AS timeframe, s.target1_price,"
                + " s.target2_price, s.break_even_at_r, s.time_stop_bars, s.entry_price,"
                + " s.setup_type,"
                + " COALESCE(s.style_atr, (r.indicators ->> 'atr14')::numeric) AS atr"
                + " FROM signal s JOIN analysis_run r ON r.id = s.analysis_run_id"
                + " WHERE s.analysis_run_id = :id")
        .param("id", decisionId)
        .query((rs, n) ->
            new PlanSeed(
                Timeframe.fromCode(rs.getString("timeframe")),
                rs.getBigDecimal("target1_price"),
                rs.getBigDecimal("atr"),
                rs.getBigDecimal("break_even_at_r"),
                rs.getObject("time_stop_bars", Integer.class),
                rs.getBigDecimal("entry_price"),
                rs.getBigDecimal("target2_price"),
                fixedRulePlan(SetupType.valueOf(rs.getString("setup_type")))))
        .optional();
  }

  /** The exit plan of a fixed rule's trade, or {@code null} when no fixed rule made it. */
  private static ExitPlan fixedRulePlan(SetupType type) {
    return switch (type) {
      case MULTI_DAY_BREAKOUT -> ExitPlan.MULTI_DAY;
      case RANGE_TRIAL -> ExitPlan.RANGE_TRIAL;
      case NEWS_FIRST_MOVE -> ExitPlan.NEWS_FIRST_MOVE;
      case GOLD_NIGHT_RETURN -> ExitPlan.GOLD_NIGHT_RETURN;
      default -> null;
    };
  }

  /** Maps one row. */
  private static TradeManagement map(ResultSet rs, int rowNum) throws SQLException {
    String kind = rs.getString("pending_kind");
    String reason = rs.getString("exit_reason");
    return new TradeManagement(
        rs.getLong("trade_id"),
        Timeframe.fromCode(rs.getString("timeframe")),
        rs.getBigDecimal("target1_price"),
        rs.getBigDecimal("target2_price"),
        rs.getBigDecimal("atr"),
        ExitPlan.valueOf(rs.getString("exit_plan")),
        ManagementStage.valueOf(rs.getString("stage")),
        rs.getBigDecimal("stop_now"),
        rs.getLong("open_contracts"),
        rs.getBigDecimal("best_price"),
        rs.getLong("partial_contracts"),
        instant(rs, "target1_hit_at"),
        instant(rs, "target2_hit_at"),
        instant(rs, "time_stop_at"),
        rs.getString("pending_client_id"),
        kind == null ? null : PendingKind.valueOf(kind),
        instant(rs, "pending_since"),
        reason == null ? null : ExitReason.valueOf(reason),
        rs.getInt("exit_attempts"),
        instant(rs, "updated_at"),
        instant(rs, "runner_since"),
        rs.getBigDecimal("runner_target"));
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
