package ai.tradepilot.backtest.pastday;

import ai.tradepilot.backtest.pastday.PastDayGame.Score;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** {@link PastDayGameRepository} on PostgreSQL (table of Flyway V90, ADR-0203). */
@Repository
public class JdbcPastDayGameRepository implements PastDayGameRepository {

  private static final TypeReference<List<PlayerOrder>> ORDERS = new TypeReference<>() {};

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the orders
   */
  public JdbcPastDayGameRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public boolean add(PastDayGame g) {
    return jdbc.sql(
                """
                INSERT INTO past_day_game (user_id, market, day, currency, orders, own_money,
                    own_trades, own_won, rules_money, rules_trades, rules_won, ai_money, ai_trades,
                    ai_won, finished_at)
                VALUES (:user, :market, :day, :currency, CAST(:orders AS jsonb), :ownMoney,
                    :ownTrades, :ownWon, :rulesMoney, :rulesTrades, :rulesWon, :aiMoney, :aiTrades,
                    :aiWon, :at)
                ON CONFLICT DO NOTHING
                """)
            .param("user", g.userId())
            .param("market", g.market())
            .param("day", g.day())
            .param("currency", g.currency())
            .param("orders", json.writeValueAsString(g.orders()))
            .param("ownMoney", g.own().money())
            .param("ownTrades", g.own().trades())
            .param("ownWon", g.own().won())
            .param("rulesMoney", g.rules().money())
            .param("rulesTrades", g.rules().trades())
            .param("rulesWon", g.rules().won())
            .param("aiMoney", g.ai() == null ? null : g.ai().money())
            .param("aiTrades", g.ai() == null ? null : g.ai().trades())
            .param("aiWon", g.ai() == null ? null : g.ai().won())
            .param("at", OffsetDateTime.ofInstant(g.finishedAt(), ZoneOffset.UTC))
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public void settle(PastDayGame game, Score ai) {
    jdbc.sql(
            """
            UPDATE past_day_game SET ai_money = :money, ai_trades = :trades, ai_won = :won
             WHERE user_id = :user AND market = :market AND day = :day AND ai_money IS NULL
            """)
        .param("money", ai.money())
        .param("trades", ai.trades())
        .param("won", ai.won())
        .param("user", game.userId())
        .param("market", game.market())
        .param("day", game.day())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<PastDayGame> games(UUID userId) {
    return jdbc.sql("SELECT * FROM past_day_game WHERE user_id = :user ORDER BY finished_at DESC")
        .param("user", userId)
        .query((rs, row) -> game(rs))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Set<LocalDate> played(UUID userId, String market) {
    return jdbc.sql(
            """
            SELECT day FROM past_day_game WHERE user_id = :user AND market = :market
            UNION
            SELECT day FROM practice_round WHERE user_id = :user AND market = :market
            """)
        .param("user", userId)
        .param("market", market)
        .query(LocalDate.class)
        .set();
  }

  private PastDayGame game(ResultSet rs) throws SQLException {
    return new PastDayGame(
        rs.getObject("user_id", UUID.class),
        rs.getString("market"),
        rs.getObject("day", LocalDate.class),
        rs.getString("currency"),
        json.readValue(rs.getString("orders"), ORDERS),
        score(rs, "own"),
        score(rs, "rules"),
        score(rs, "ai"),
        rs.getObject("finished_at", OffsetDateTime.class).toInstant());
  }

  /** One trader's columns, or {@code null} when they are empty. */
  private static Score score(ResultSet rs, String who) throws SQLException {
    BigDecimal money = rs.getBigDecimal(who + "_money");
    return money == null
        ? null
        : new Score(money, rs.getInt(who + "_trades"), rs.getInt(who + "_won"));
  }
}
