package ai.tradepilot.backtest.pastday;

import ai.tradepilot.backtest.pastday.PastDayGame.Score;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@link PracticeRepository} on PostgreSQL (table of Flyway V91, ADR-0205). */
@Repository
public class JdbcPracticeRepository implements PracticeRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc database access
   */
  public JdbcPracticeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public void add(PracticeRound r, Instant at) {
    jdbc.sql(
            """
            INSERT INTO practice_round (user_id, account, practice_day, market, day, created_at)
            VALUES (:user, :account, :on, :market, :day, :at)
            ON CONFLICT DO NOTHING
            """)
        .param("user", r.userId())
        .param("account", r.account())
        .param("on", r.on())
        .param("market", r.market())
        .param("day", r.day())
        .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<PracticeRound> rounds(UUID userId, String account) {
    return jdbc.sql(
            """
            SELECT p.user_id, p.account, p.practice_day, p.market, p.day, g.currency, g.own_money,
                   g.own_trades, g.own_won, g.rules_money, g.rules_trades, g.rules_won
              FROM practice_round p
              LEFT JOIN past_day_game g
                ON g.user_id = p.user_id AND g.market = p.market AND g.day = p.day
             WHERE p.user_id = :user AND p.account = :account
             ORDER BY p.practice_day DESC
            """)
        .param("user", userId)
        .param("account", account)
        .query((rs, row) -> round(rs))
        .list();
  }

  private static PracticeRound round(ResultSet rs) throws SQLException {
    String currency = rs.getString("currency");
    return new PracticeRound(
        rs.getObject("user_id", UUID.class),
        rs.getString("account"),
        rs.getObject("practice_day", LocalDate.class),
        rs.getString("market"),
        rs.getObject("day", LocalDate.class),
        currency == null
            ? null
            : new PracticeRound.Result(currency, score(rs, "own"), score(rs, "rules")));
  }

  private static Score score(ResultSet rs, String who) throws SQLException {
    BigDecimal money = rs.getBigDecimal(who + "_money");
    return new Score(money, rs.getInt(who + "_trades"), rs.getInt(who + "_won"));
  }
}
