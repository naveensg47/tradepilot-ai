package ai.tradepilot.signal.tradereview;

import ai.tradepilot.analysis.tradereview.TradeCause;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link TradeReviewRepository} with plain JDBC (ADR-0010). It owns
 * {@code trade_review}; tables {@code trade}, {@code trade_management} and {@code trade_event}
 * belong to the execution module and are only read here, as in {@code JdbcStopOuts}.
 */
@Repository
public class JdbcTradeReviewRepository implements TradeReviewRepository {

  /**
   * A closed trade with its plan. The price gap stored at the entry turns testnet prices back into
   * real-market ones (ADR-0113).
   */
  private static final String TRADE =
      """
      SELECT t.id AS t_id, t.symbol, t.direction, s.setup_type, s.trading_style, t.opened_at,
             t.closed_at, t.entry_price - COALESCE(t.price_shift, 0) AS entry,
             t.exit_price - COALESCE(t.price_shift, 0) AS exit,
             t.stop_price - COALESCE(t.price_shift, 0) AS stop,
             COALESCE(m.target1_price - COALESCE(t.price_shift, 0), s.target1_price) AS target1,
             m.target1_hit_at IS NOT NULL AS target1_hit, t.pnl, t.fees, t.risk_amount,
             t.exit_reason, d.ai_judgement ->> 'summary' AS plan_summary,
             d.ai_judgement ->> 'reasoning' AS plan_reasoning,
             d.ai_judgement ->> 'invalidation' AS plan_invalidation, r.*
        FROM trade t
        LEFT JOIN trade_management m ON m.trade_id = t.id
        LEFT JOIN signal s ON s.analysis_run_id = t.decision_id
        LEFT JOIN analysis_run d ON d.id = t.decision_id
        LEFT JOIN trade_review r ON r.trade_id = t.id
       WHERE t.status = 'CLOSED' AND t.pnl IS NOT NULL AND t.entry_price IS NOT NULL
         AND t.exit_price IS NOT NULL AND t.opened_at IS NOT NULL AND t.closed_at IS NOT NULL
      """;

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeReviewRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ClosedTrade> nextToReview(
      UUID userId, Instant since, Instant retryBefore, int maxAttempts) {
    return jdbc.sql(
            TRADE
                + """
                  AND t.user_id = :user AND t.closed_at >= :since
                  AND (r.id IS NULL
                       OR (NOT r.by_ai AND r.attempts < :max AND r.reviewed_at < :retry))
                ORDER BY r.id IS NOT NULL, t.closed_at DESC, t.id DESC LIMIT 1
                """)
        .param("user", userId)
        .param("since", utc(since))
        .param("max", maxAttempts)
        .param("retry", utc(retryBefore))
        .query(JdbcTradeReviewRepository::trade)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<Step> steps(long tradeId) {
    return jdbc.sql("SELECT at, detail FROM trade_event WHERE trade_id = :id ORDER BY at, id")
        .param("id", tradeId)
        .query((rs, row) -> new Step(instant(rs, "at"), rs.getString("detail")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void save(TradeReview r) {
    jdbc.sql(
            """
            INSERT INTO trade_review (trade_id, reviewed_at, by_ai, cause, went_right, went_wrong,
                                      lesson, unavailable, best_points, worst_points, facts,
                                      prompt_version, ai_model, ai_input_tokens, ai_output_tokens)
            VALUES (:trade, :at, :byAi, :cause, :right, :wrong, :lesson, :unavailable, :best, :worst,
                    :facts, :prompt, :model, :input, :output)
            ON CONFLICT (trade_id) DO UPDATE
                SET reviewed_at = EXCLUDED.reviewed_at, by_ai = EXCLUDED.by_ai,
                    cause = EXCLUDED.cause, went_right = EXCLUDED.went_right,
                    went_wrong = EXCLUDED.went_wrong, lesson = EXCLUDED.lesson,
                    unavailable = EXCLUDED.unavailable,
                    best_points = COALESCE(EXCLUDED.best_points, trade_review.best_points),
                    worst_points = COALESCE(EXCLUDED.worst_points, trade_review.worst_points),
                    facts = EXCLUDED.facts, prompt_version = EXCLUDED.prompt_version,
                    ai_model = EXCLUDED.ai_model, attempts = trade_review.attempts + 1,
                    ai_input_tokens = trade_review.ai_input_tokens + EXCLUDED.ai_input_tokens,
                    ai_output_tokens = trade_review.ai_output_tokens + EXCLUDED.ai_output_tokens
                WHERE NOT trade_review.by_ai
            """)
        .param("trade", r.trade().id())
        .param("at", utc(r.reviewedAt()))
        .param("byAi", r.byAi())
        .param("cause", r.cause() == null ? null : r.cause().name(), Types.VARCHAR)
        .param("right", r.wentRight(), Types.VARCHAR)
        .param("wrong", r.wentWrong(), Types.VARCHAR)
        .param("lesson", r.lesson(), Types.VARCHAR)
        .param("unavailable", r.unavailable(), Types.VARCHAR)
        .param("best", r.best(), Types.NUMERIC)
        .param("worst", r.worst(), Types.NUMERIC)
        .param("facts", r.facts())
        .param("prompt", r.promptVersion())
        .param("model", r.aiModel(), Types.VARCHAR)
        .param("input", r.inputTokens())
        .param("output", r.outputTokens())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeReview> findToFollow(Instant closedAfter, Instant closedBefore) {
    return jdbc.sql(
            TRADE
                + " AND r.id IS NOT NULL AND r.followed_at IS NULL"
                + " AND t.closed_at >= :after AND t.closed_at < :before ORDER BY t.closed_at")
        .param("after", utc(closedAfter))
        .param("before", utc(closedBefore))
        .query(JdbcTradeReviewRepository::review)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void saveAfter(long tradeId, PricePath.After after, Instant at) {
    jdbc.sql(
            """
            UPDATE trade_review SET after_target1 = :target1, after_best = :best,
                   after_worst = :worst, followed_at = :at
             WHERE trade_id = :trade AND followed_at IS NULL
            """)
        .param("target1", after.target1())
        .param("best", after.best())
        .param("worst", after.worst())
        .param("at", utc(at))
        .param("trade", tradeId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeReview> findSince(UUID userId, Instant since) {
    return jdbc.sql(
            TRADE
                + " AND r.id IS NOT NULL AND t.user_id = :user AND t.closed_at >= :since"
                + " ORDER BY t.closed_at DESC, t.id DESC")
        .param("user", userId)
        .param("since", utc(since))
        .query(JdbcTradeReviewRepository::review)
        .list();
  }

  /** Maps the trade part of a row. */
  private static ClosedTrade trade(ResultSet rs, int row) throws SQLException {
    return new ClosedTrade(
        rs.getLong("t_id"),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        rs.getString("setup_type"),
        rs.getString("trading_style"),
        instant(rs, "opened_at"),
        instant(rs, "closed_at"),
        rs.getBigDecimal("entry"),
        rs.getBigDecimal("exit"),
        rs.getBigDecimal("stop"),
        rs.getBigDecimal("target1"),
        rs.getBoolean("target1_hit"),
        rs.getBigDecimal("pnl"),
        rs.getBigDecimal("fees"),
        rs.getBigDecimal("risk_amount"),
        rs.getString("exit_reason"),
        rs.getString("plan_summary"),
        rs.getString("plan_reasoning"),
        rs.getString("plan_invalidation"));
  }

  /** Maps a row with its review. */
  private static TradeReview review(ResultSet rs, int row) throws SQLException {
    String cause = rs.getString("cause");
    BigDecimal afterBest = rs.getBigDecimal("after_best");
    return new TradeReview(
        trade(rs, row),
        instant(rs, "reviewed_at"),
        rs.getBoolean("by_ai"),
        cause == null ? null : TradeCause.valueOf(cause),
        rs.getString("went_right"),
        rs.getString("went_wrong"),
        rs.getString("lesson"),
        rs.getString("unavailable"),
        rs.getBigDecimal("best_points"),
        rs.getBigDecimal("worst_points"),
        afterBest == null
            ? null
            : new PricePath.After(
                rs.getBoolean("after_target1"), afterBest, rs.getBigDecimal("after_worst")),
        rs.getString("facts"),
        rs.getString("prompt_version"),
        rs.getString("ai_model"),
        rs.getLong("ai_input_tokens"),
        rs.getLong("ai_output_tokens"));
  }

  /** Reads a TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }

  /** An instant as a UTC timestamp for PostgreSQL. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
