package ai.tradepilot.signal.ask;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation of {@link ChartQuestionRepository}. */
@Repository
public class JdbcChartQuestionRepository implements ChartQuestionRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcChartQuestionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public void save(ChartQuestion q) {
    jdbc.sql(
            """
            INSERT INTO chart_question (user_id, symbol, asked_at, price, question, answer,
                                        changes_mind, prompt_version, ai_model, ai_input_tokens,
                                        ai_output_tokens, cost_usd)
            VALUES (:user, :symbol, :askedAt, :price, :question, :answer,
                    :changesMind, :promptVersion, :model, :input, :output, :cost)
            """)
        .param("user", q.userId())
        .param("symbol", q.symbol())
        .param("askedAt", q.askedAt().atOffset(ZoneOffset.UTC))
        .param("price", q.price())
        .param("question", q.question())
        .param("answer", q.answer())
        .param("changesMind", q.changesMind())
        .param("promptVersion", q.promptVersion())
        .param("model", q.aiModel())
        .param("input", q.inputTokens())
        .param("output", q.outputTokens())
        .param("cost", q.costDollars())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<ChartQuestion> answered(UUID userId, String symbol, Instant since, int limit) {
    return jdbc.sql(
            """
            SELECT * FROM chart_question
             WHERE user_id = :user AND symbol = :symbol AND asked_at >= :since
               AND answer IS NOT NULL
             ORDER BY asked_at DESC, id DESC
             LIMIT :limit
            """)
        .param("user", userId)
        .param("symbol", symbol)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .query(JdbcChartQuestionRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Spent spentSince(Instant since) {
    return jdbc.sql(
            """
            SELECT count(*) AS questions, coalesce(sum(cost_usd), 0) AS dollars
              FROM chart_question
             WHERE asked_at >= :since
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query((rs, row) -> new Spent(rs.getLong("questions"), rs.getBigDecimal("dollars")))
        .single();
  }

  /** Reads one row. */
  private static ChartQuestion map(ResultSet rs, int row) throws SQLException {
    return new ChartQuestion(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        rs.getString("symbol"),
        rs.getObject("asked_at", OffsetDateTime.class).toInstant(),
        rs.getBigDecimal("price"),
        rs.getString("question"),
        rs.getString("answer"),
        rs.getString("changes_mind"),
        rs.getString("prompt_version"),
        rs.getString("ai_model"),
        rs.getLong("ai_input_tokens"),
        rs.getLong("ai_output_tokens"),
        rs.getBigDecimal("cost_usd"));
  }
}
