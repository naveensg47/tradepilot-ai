package ai.tradepilot.backtest.tradefilm;

import java.math.BigDecimal;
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

/**
 * Reads a trade's film from the tables that recorded it: {@code ready_trade}, {@code second_look},
 * {@code trade_opinion}, {@code trade_event}, {@code trade_review} and {@code analysis_run}. Read
 * only; the tables are documented where they are created.
 */
@Repository
public class JdbcTradeFilmSource implements TradeFilmSource {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeFilmSource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<FilmedTrade> trade(UUID userId, long tradeId) {
    return jdbc.sql(
            """
            SELECT t.id, t.decision_id, t.symbol, t.opened_at, t.closed_at, t.price_shift,
                   (SELECT r.id FROM ready_trade r WHERE r.fired_decision_id = t.decision_id
                     LIMIT 1) AS plan_id
              FROM trade t WHERE t.id = :id AND t.user_id = :user
            """)
        .param("id", tradeId)
        .param("user", userId)
        .query((rs, n) -> {
          BigDecimal shift = rs.getBigDecimal("price_shift");
          return new FilmedTrade(
              rs.getLong("id"),
              rs.getLong("decision_id"),
              rs.getString("symbol"),
              rs.getObject("plan_id", Long.class),
              instant(rs, "opened_at"),
              instant(rs, "closed_at"),
              shift == null ? BigDecimal.ZERO : shift);
        })
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<FilmStep> steps(FilmedTrade trade) {
    return jdbc.sql(
            """
            SELECT created_at AS at, 'PLAN' AS kind, NULL AS code, reason AS text
              FROM ready_trade WHERE id = :plan
            UNION ALL
            SELECT looked_at, 'SECOND_LOOK', verdict, reason
              FROM second_look WHERE ready_trade_id = :plan
            UNION ALL
            SELECT given_at, 'OPINION', verdict,
                   concat_ws(' ', 'For it: ' || in_favour, 'Against it: ' || against,
                             'To watch: ' || watch)
              FROM trade_opinion WHERE trade_id = :trade AND by_ai
            UNION ALL
            (SELECT at, 'TRADE', event_type, detail
              FROM trade_event WHERE trade_id = :trade ORDER BY at, id)
            UNION ALL
            SELECT reviewed_at, 'REVIEW', cause, lesson
              FROM trade_review WHERE trade_id = :trade AND by_ai
            """)
        .param("plan", trade.planId(), java.sql.Types.BIGINT)
        .param("trade", trade.id())
        .query(JdbcTradeFilmSource::step)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<FilmStep> reads(String symbol, Instant from, Instant to) {
    // Rules store their decisions here too; only a real answer of the AI names a model.
    return jdbc.sql(
            """
            SELECT decided_at AS at, 'READ' AS kind,
                   CASE WHEN (ai_judgement->>'trade')::boolean
                        THEN COALESCE(ai_judgement->>'direction', 'NONE') ELSE 'NONE' END AS code,
                   COALESCE(NULLIF(ai_judgement->>'summary', ''), ai_judgement->>'reasoning')
                       AS text
              FROM analysis_run
             WHERE symbol = :symbol AND decided_at >= :from AND decided_at < :to
               AND ai_judgement IS NOT NULL AND ai_model IS NOT NULL
             ORDER BY decided_at, id
            """)
        .param("symbol", symbol)
        .param("from", from.atOffset(ZoneOffset.UTC))
        .param("to", to.atOffset(ZoneOffset.UTC))
        .query(JdbcTradeFilmSource::step)
        .list();
  }

  /** Maps one moment. */
  private static FilmStep step(ResultSet rs, int n) throws SQLException {
    return new FilmStep(
        instant(rs, "at"),
        FilmStep.Kind.valueOf(rs.getString("kind")),
        rs.getString("code"),
        rs.getString("text"));
  }

  /** A moment from a row, or null. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }
}
