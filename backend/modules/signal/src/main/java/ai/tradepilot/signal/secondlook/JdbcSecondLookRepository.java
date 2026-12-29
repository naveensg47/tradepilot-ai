package ai.tradepilot.signal.secondlook;

import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import ai.tradepilot.common.domain.Direction;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation of {@link SecondLookRepository} with plain JDBC (ADR-0010). */
@Repository
public class JdbcSecondLookRepository implements SecondLookRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcSecondLookRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public void save(SecondLook l) {
    jdbc.sql(
            """
            INSERT INTO second_look (ready_trade_id, symbol, direction, looked_at, entry_price,
                                     stop_price, target1_price, verdict, reason, waited_ms,
                                     price_after, prompt_version, ai_model, ai_input_tokens,
                                     ai_output_tokens, cost_usd)
            VALUES (:trade, :symbol, :direction, :at, :entry, :stop, :target, :verdict, :reason,
                    :waited, :after, :prompt, :model, :input, :output, :cost)
            ON CONFLICT (ready_trade_id) DO NOTHING
            """)
        .param("trade", l.readyTradeId())
        .param("symbol", l.symbol())
        .param("direction", l.direction().name())
        .param("at", utc(l.lookedAt()))
        .param("entry", l.entry())
        .param("stop", l.stop())
        .param("target", l.target1())
        .param("verdict", l.verdict().name())
        .param("reason", l.reason())
        .param("waited", l.waitedMillis())
        .param("after", l.priceAfter(), Types.NUMERIC)
        .param("prompt", l.promptVersion())
        .param("model", l.aiModel(), Types.VARCHAR)
        .param("input", l.inputTokens())
        .param("output", l.outputTokens())
        .param("cost", l.costDollars())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<SecondLook> findOpen() {
    return jdbc.sql("SELECT * FROM second_look WHERE outcome IS NULL ORDER BY looked_at, id")
        .query(JdbcSecondLookRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void settle(long id, SecondLookScorer.Result result) {
    jdbc.sql(
            """
            UPDATE second_look SET outcome = :outcome, points = :points, settled_at = :at
             WHERE id = :id AND outcome IS NULL
            """)
        .param("outcome", result.outcome().name())
        .param("points", result.points())
        .param("at", utc(result.at()))
        .param("id", id)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<SecondLook> findSince(Instant since) {
    return jdbc.sql(
            "SELECT * FROM second_look WHERE looked_at >= :since ORDER BY looked_at DESC, id DESC")
        .param("since", utc(since))
        .query(JdbcSecondLookRepository::map)
        .list();
  }

  /** Maps a row. */
  private static SecondLook map(ResultSet rs, int row) throws SQLException {
    String outcome = rs.getString("outcome");
    OffsetDateTime settled = rs.getObject("settled_at", OffsetDateTime.class);
    return new SecondLook(
        rs.getLong("id"),
        rs.getLong("ready_trade_id"),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        rs.getObject("looked_at", OffsetDateTime.class).toInstant(),
        rs.getBigDecimal("entry_price"),
        rs.getBigDecimal("stop_price"),
        rs.getBigDecimal("target1_price"),
        SecondLookVerdict.valueOf(rs.getString("verdict")),
        rs.getString("reason"),
        rs.getLong("waited_ms"),
        rs.getBigDecimal("price_after"),
        rs.getString("prompt_version"),
        rs.getString("ai_model"),
        rs.getLong("ai_input_tokens"),
        rs.getLong("ai_output_tokens"),
        rs.getBigDecimal("cost_usd"),
        outcome == null ? null : SecondLookOutcome.valueOf(outcome),
        rs.getBigDecimal("points"),
        settled == null ? null : settled.toInstant());
  }

  /** An instant as a UTC timestamp for PostgreSQL. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
