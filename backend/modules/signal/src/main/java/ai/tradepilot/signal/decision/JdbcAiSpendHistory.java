package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads AI usage from the token counts stored on each decision (table {@code analysis_run}), each
 * nightly review (table {@code daily_review}, ADR-0043), each question about a chart (table {@code
 * chart_question}, ADR-0125) and each second look before an entry (table {@code second_look},
 * ADR-0134), each review of a closed trade (table {@code trade_review}, ADR-0135) and each opinion
 * on a rule's trade (table {@code trade_opinion}, ADR-0175), so the daily AI spending cap survives
 * a restart (ADR-0025).
 */
@Repository
public class JdbcAiSpendHistory implements AiSpendHistory {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcAiSpendHistory(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public AiUsage usedSince(Instant since) {
    return jdbc.sql(
            """
            SELECT count(*) AS calls, coalesce(sum(input), 0) AS input,
                   coalesce(sum(output), 0) AS output
              FROM (SELECT ai_input_tokens AS input, ai_output_tokens AS output
                      FROM analysis_run
                     WHERE decided_at >= :since
                       AND coalesce(ai_input_tokens, 0) + coalesce(ai_output_tokens, 0) > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM daily_review
                     WHERE created_at >= :since
                       AND ai_input_tokens + ai_output_tokens > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM chart_question
                     WHERE asked_at >= :since
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM second_look
                     WHERE looked_at >= :since
                       AND ai_input_tokens + ai_output_tokens > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM trade_review
                     WHERE reviewed_at >= :since
                       AND ai_input_tokens + ai_output_tokens > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM trade_opinion
                     WHERE given_at >= :since
                       AND ai_input_tokens + ai_output_tokens > 0) AS calls
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query((rs, row) ->
            new AiUsage(rs.getLong("calls"), rs.getLong("input"), rs.getLong("output")))
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public AiUsage usedSinceByModel(Instant since, String modelPrefix) {
    return jdbc.sql(
            """
            SELECT count(*) AS calls, coalesce(sum(input), 0) AS input,
                   coalesce(sum(output), 0) AS output
              FROM (SELECT ai_input_tokens AS input, ai_output_tokens AS output
                      FROM analysis_run
                     WHERE decided_at >= :since AND ai_model LIKE :model
                       AND coalesce(ai_input_tokens, 0) + coalesce(ai_output_tokens, 0) > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM daily_review
                     WHERE created_at >= :since AND ai_model LIKE :model
                       AND ai_input_tokens + ai_output_tokens > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM chart_question
                     WHERE asked_at >= :since AND ai_model LIKE :model
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM second_look
                     WHERE looked_at >= :since AND ai_model LIKE :model
                       AND ai_input_tokens + ai_output_tokens > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM trade_review
                     WHERE reviewed_at >= :since AND ai_model LIKE :model
                       AND ai_input_tokens + ai_output_tokens > 0
                    UNION ALL
                    SELECT ai_input_tokens, ai_output_tokens
                      FROM trade_opinion
                     WHERE given_at >= :since AND ai_model LIKE :model
                       AND ai_input_tokens + ai_output_tokens > 0) AS calls
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .param("model", modelPrefix.replace("%", "") + "%")
        .query((rs, row) ->
            new AiUsage(rs.getLong("calls"), rs.getLong("input"), rs.getLong("output")))
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal pastTestDollarsSince(Instant since) {
    // What is still being answered counts at the most it can cost (ADR-0137, ADR-0200).
    return jdbc.sql(
            """
            SELECT coalesce(sum(usd), 0)
              FROM (SELECT coalesce(cost_usd, reserved_usd) AS usd
                      FROM ai_test_batch
                     WHERE sent_at >= :since
                    UNION ALL
                    SELECT coalesce(cost_usd, reserved_usd)
                      FROM past_day_ai
                     WHERE sent_at >= :since) AS past
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query(BigDecimal.class)
        .single();
  }
}
