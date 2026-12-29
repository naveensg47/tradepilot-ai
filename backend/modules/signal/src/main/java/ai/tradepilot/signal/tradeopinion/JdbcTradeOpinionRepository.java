package ai.tradepilot.signal.tradeopinion;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import ai.tradepilot.common.domain.Direction;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link TradeOpinionRepository} with plain JDBC (ADR-0010). It owns
 * {@code trade_opinion}; table {@code trade} belongs to the execution module and is only read here.
 */
@Repository
public class JdbcTradeOpinionRepository implements TradeOpinionRepository {

  /** The setups a fixed rule trades without the AI. */
  private static final List<String> FIXED_RULES =
      Arrays.stream(SetupType.values()).filter(SetupType::byFixedRule).map(Enum::name).toList();

  /**
   * Running trades of a rule that still need an opinion. A decision without a prompt version was
   * made without asking the AI; an adopted strategy the AI had to agree with has one (ADR-0143).
   */
  private static final String OPEN_WITHOUT_OPINION =
      """
        FROM trade t
        JOIN signal s ON s.analysis_run_id = t.decision_id
        JOIN analysis_run d ON d.id = t.decision_id
        LEFT JOIN trade_opinion o ON o.trade_id = t.id
       WHERE t.user_id = :user AND t.status = 'OPEN' AND t.entry_price IS NOT NULL
         AND t.opened_at >= :since AND d.prompt_version IS NULL
         AND (s.adopted_strategy_id IS NOT NULL OR s.setup_type IN (:rules))
         AND (o.trade_id IS NULL OR NOT o.by_ai)
      """;

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeOpinionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<RuleTrade> next(UUID userId, Instant openedSince, Instant retryBefore) {
    return jdbc.sql(
            """
            SELECT t.id, t.decision_id, t.symbol, t.direction, s.trading_style, t.opened_at,
                   t.entry_price - COALESCE(t.price_shift, 0) AS entry,
                   t.stop_price - COALESCE(t.price_shift, 0) AS stop,
                   t.take_profit_price - COALESCE(t.price_shift, 0) AS target
            """
                + OPEN_WITHOUT_OPINION
                + """
                  AND (o.trade_id IS NULL OR o.given_at < :retry)
                ORDER BY o.trade_id IS NOT NULL, t.opened_at DESC, t.id DESC LIMIT 1
                """)
        .param("user", userId)
        .param("since", utc(openedSince))
        .param("rules", FIXED_RULES)
        .param("retry", utc(retryBefore))
        .query(JdbcTradeOpinionRepository::trade)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(TradeOpinion opinion, String facts, String promptVersion) {
    TradeOpinionNotes n = opinion.notes();
    AiCallInfo call = n.call();
    jdbc.sql(
            """
            INSERT INTO trade_opinion (trade_id, given_at, by_ai, verdict, in_favour, against, watch,
                                       unavailable, facts, prompt_version, ai_model,
                                       ai_input_tokens, ai_output_tokens)
            VALUES (:trade, :at, :byAi, :verdict, :inFavour, :against, :watch, :unavailable, :facts,
                    :prompt, :model, :input, :output)
            ON CONFLICT (trade_id) DO UPDATE
                SET given_at = EXCLUDED.given_at, by_ai = EXCLUDED.by_ai,
                    verdict = EXCLUDED.verdict, in_favour = EXCLUDED.in_favour,
                    against = EXCLUDED.against, watch = EXCLUDED.watch,
                    unavailable = EXCLUDED.unavailable, facts = EXCLUDED.facts,
                    prompt_version = EXCLUDED.prompt_version, ai_model = EXCLUDED.ai_model,
                    ai_input_tokens = trade_opinion.ai_input_tokens + EXCLUDED.ai_input_tokens,
                    ai_output_tokens = trade_opinion.ai_output_tokens + EXCLUDED.ai_output_tokens
                WHERE NOT trade_opinion.by_ai
            """)
        .param("trade", opinion.tradeId())
        .param("at", utc(opinion.givenAt()))
        .param("byAi", n.written())
        .param("verdict", n.verdict() == null ? null : n.verdict().name(), Types.VARCHAR)
        .param("inFavour", n.inFavour(), Types.VARCHAR)
        .param("against", n.against(), Types.VARCHAR)
        .param("watch", n.watch(), Types.VARCHAR)
        .param("unavailable", n.unavailable(), Types.VARCHAR)
        .param("facts", facts)
        .param("prompt", promptVersion)
        .param("model", call == null ? null : call.model(), Types.VARCHAR)
        .param("input", call == null ? 0 : call.inputTokens())
        .param("output", call == null ? 0 : call.outputTokens())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<TradeOpinion> find(UUID userId, long decisionId) {
    return jdbc.sql(
            """
            SELECT o.trade_id, o.given_at, o.verdict, o.in_favour, o.against, o.watch, o.unavailable
              FROM trade_opinion o
              JOIN trade t ON t.id = o.trade_id
             WHERE t.user_id = :user AND t.decision_id = :decision
             ORDER BY o.trade_id DESC LIMIT 1
            """)
        .param("user", userId)
        .param("decision", decisionId)
        .query(JdbcTradeOpinionRepository::opinion)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public boolean waiting(UUID userId, long decisionId, Instant openedSince) {
    return jdbc.sql(
            "SELECT EXISTS (SELECT 1 " + OPEN_WITHOUT_OPINION + " AND t.decision_id = :decision)")
        .param("user", userId)
        .param("since", utc(openedSince))
        .param("rules", FIXED_RULES)
        .param("decision", decisionId)
        .query(Boolean.class)
        .single();
  }

  /** Maps a trade. */
  private static RuleTrade trade(ResultSet rs, int row) throws SQLException {
    return new RuleTrade(
        rs.getLong("id"),
        rs.getLong("decision_id"),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        rs.getString("trading_style"),
        rs.getObject("opened_at", OffsetDateTime.class).toInstant(),
        rs.getBigDecimal("entry"),
        rs.getBigDecimal("stop"),
        rs.getBigDecimal("target"));
  }

  /** Maps an opinion. The AI call's numbers stay in the table, for the daily cap and the audit. */
  private static TradeOpinion opinion(ResultSet rs, int row) throws SQLException {
    String verdict = rs.getString("verdict");
    return new TradeOpinion(
        rs.getLong("trade_id"),
        rs.getObject("given_at", OffsetDateTime.class).toInstant(),
        new TradeOpinionNotes(
            verdict == null ? null : TradeVerdict.valueOf(verdict),
            rs.getString("in_favour"),
            rs.getString("against"),
            rs.getString("watch"),
            null,
            rs.getString("unavailable")));
  }

  /** An instant as a UTC timestamp for PostgreSQL. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
