package ai.tradepilot.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** PostgreSQL storage of the workshop; owns the {@code workshop_*} tables (Flyway V89). */
@Repository
public class JdbcWorkshopStore implements SearchStore, AdoptionStore, LeagueStore {

  /** Searches kept per account; their reports are large and only the newest is shown. */
  private static final int KEPT_SEARCHES = 20;

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc client bound to the application data source
   * @param json writes and reads cards and reports
   */
  public JdbcWorkshopStore(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public long start(String account, Instant at) {
    return jdbc.sql(
            """
            INSERT INTO workshop_search (account, status, progress, started_at)
            VALUES (:account, 'RUNNING', 'Starting', :at) RETURNING id
            """)
        .param("account", account)
        .param("at", utc(at))
        .query(Long.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public void progress(long id, String line) {
    jdbc.sql("UPDATE workshop_search SET progress = :line WHERE id = :id")
        .param("line", line)
        .param("id", id)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void end(long id, SearchRun.Status status, String line, SearchReport report, Instant at) {
    jdbc.sql(
            """
            UPDATE workshop_search SET status = :status, progress = :line, report = :report::jsonb,
                finished_at = :at WHERE id = :id
            """)
        .param("status", status.name())
        .param("line", line)
        .param("report", report == null ? null : json.writeValueAsString(report))
        .param("at", utc(at))
        .param("id", id)
        .update();
    jdbc.sql(
            """
            DELETE FROM workshop_search WHERE id IN (
              SELECT s.id FROM workshop_search s JOIN workshop_search me ON me.account = s.account
              WHERE me.id = :id ORDER BY s.id DESC OFFSET :kept)
            """)
        .param("id", id)
        .param("kept", KEPT_SEARCHES)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void failRunning(Instant at) {
    jdbc.sql(
            """
            UPDATE workshop_search SET status = 'FAILED', progress = 'The app was stopped.',
                finished_at = :at WHERE status = 'RUNNING'
            """)
        .param("at", utc(at))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<SearchRun> newest(String account) {
    return jdbc.sql(
            "SELECT * FROM workshop_search WHERE account = :account ORDER BY id DESC LIMIT 1")
        .param("account", account)
        .query(this::search)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<SearchRun> newestDone(String account) {
    return jdbc.sql(
            """
            SELECT * FROM workshop_search WHERE account = :account AND status = 'DONE'
            ORDER BY id DESC LIMIT 1
            """)
        .param("account", account)
        .query(this::search)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<Adoption> all(String account) {
    return jdbc.sql("SELECT * FROM workshop_adoption WHERE account = :account ORDER BY id DESC")
        .param("account", account)
        .query((rs, n) ->
            new Adoption(
                rs.getLong("id"),
                rs.getString("account"),
                card(rs),
                rs.getString("past_test"),
                instant(rs, "adopted_at"),
                instant(rs, "ended_at")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void adopt(String account, StrategyCard card, String pastTest, Instant at) {
    end(account, card.market(), card.type(), at);
    jdbc.sql(
            """
            INSERT INTO workshop_adoption (account, market, type, strategy_id, card, past_test,
                adopted_at)
            VALUES (:account, :market, :type, :strategy, :card::jsonb, :pastTest, :at)
            """)
        .param("account", account)
        .param("market", card.market())
        .param("type", card.type().name())
        .param("strategy", card.id())
        .param("card", json.writeValueAsString(card))
        .param("pastTest", pastTest)
        .param("at", utc(at))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean end(String account, String market, TradingStyle type, Instant at) {
    return jdbc.sql(
                """
                UPDATE workshop_adoption SET ended_at = :at
                WHERE account = :account AND market = :market AND type = :type AND ended_at IS NULL
                """)
            .param("at", utc(at))
            .param("account", account)
            .param("market", market)
            .param("type", type.name())
            .update()
        > 0;
  }

  /** {@inheritDoc} */
  @Override
  public List<LeagueMember> members(String account) {
    Map<Long, List<PlayedTrade>> trades = new HashMap<>();
    jdbc.sql(
            """
            SELECT t.* FROM workshop_league_trade t
            JOIN workshop_league_member m ON m.id = t.member_id
            WHERE m.account = :account ORDER BY t.opened_at
            """)
        .param("account", account)
        .query(rs -> {
          trades.computeIfAbsent(rs.getLong("member_id"), k -> new ArrayList<>()).add(trade(rs));
        });
    return jdbc.sql("SELECT * FROM workshop_league_member WHERE account = :account ORDER BY id")
        .param("account", account)
        .query((rs, n) ->
            new LeagueMember(
                rs.getLong("id"),
                card(rs),
                instant(rs, "joined_at"),
                instant(rs, "left_at"),
                List.copyOf(trades.getOrDefault(rs.getLong("id"), List.of()))))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public boolean join(String account, StrategyCard card, Instant at) {
    return jdbc.sql(
                """
                INSERT INTO workshop_league_member (account, market, type, strategy_id, card,
                    joined_at)
                VALUES (:account, :market, :type, :strategy, :card::jsonb, :at)
                ON CONFLICT (account, strategy_id) DO NOTHING
                """)
            .param("account", account)
            .param("market", card.market())
            .param("type", card.type().name())
            .param("strategy", card.id())
            .param("card", json.writeValueAsString(card))
            .param("at", utc(at))
            .update()
        > 0;
  }

  /** {@inheritDoc} */
  @Override
  public void leave(long id, Instant at) {
    jdbc.sql("UPDATE workshop_league_member SET left_at = :at WHERE id = :id AND left_at IS NULL")
        .param("at", utc(at))
        .param("id", id)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void add(long id, List<PlayedTrade> trades) {
    for (PlayedTrade t : trades) {
      jdbc.sql(
              """
              INSERT INTO workshop_league_trade (member_id, opened_at, closed_at, direction, entry,
                  exit, result, cost, ended)
              VALUES (:member, :opened, :closed, :direction, :entry, :exit, :result, :cost, :ended)
              ON CONFLICT (member_id, opened_at) DO NOTHING
              """)
          .param("member", id)
          .param("opened", utc(t.openedAt()))
          .param("closed", utc(t.closedAt()))
          .param("direction", t.direction())
          .param("entry", t.entry())
          .param("exit", t.exit())
          .param("result", t.r())
          .param("cost", t.cost())
          .param("ended", t.ended())
          .update();
    }
  }

  /** Maps a search. */
  private SearchRun search(ResultSet rs, int n) throws SQLException {
    String report = rs.getString("report");
    return new SearchRun(
        rs.getLong("id"),
        rs.getString("account"),
        SearchRun.Status.valueOf(rs.getString("status")),
        rs.getString("progress"),
        instant(rs, "started_at"),
        instant(rs, "finished_at"),
        report == null ? null : json.readValue(report, SearchReport.class));
  }

  /** Maps a league trade. */
  private static PlayedTrade trade(ResultSet rs) throws SQLException {
    return new PlayedTrade(
        instant(rs, "opened_at"),
        instant(rs, "closed_at"),
        rs.getInt("direction"),
        rs.getDouble("entry"),
        rs.getDouble("exit"),
        rs.getDouble("result"),
        rs.getDouble("cost"),
        rs.getString("ended"));
  }

  /** Reads the card of a row. */
  private StrategyCard card(ResultSet rs) throws SQLException {
    return json.readValue(rs.getString("card"), StrategyCard.class);
  }

  /** A moment as the driver wants it. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }

  /** A moment from a row, or null. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }
}
