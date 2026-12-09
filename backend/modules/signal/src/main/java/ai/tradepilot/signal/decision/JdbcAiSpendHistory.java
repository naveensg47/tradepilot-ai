package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads AI usage from the token counts stored on each decision (table {@code analysis_run}), so the
 * daily AI spending cap survives a restart (ADR-0025).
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
            SELECT count(*) AS calls, coalesce(sum(ai_input_tokens), 0) AS input,
                   coalesce(sum(ai_output_tokens), 0) AS output
              FROM analysis_run
             WHERE decided_at >= :since
               AND coalesce(ai_input_tokens, 0) + coalesce(ai_output_tokens, 0) > 0
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query((rs, row) ->
            new AiUsage(rs.getLong("calls"), rs.getLong("input"), rs.getLong("output")))
        .single();
  }
}
