package ai.tradepilot.signal.newsmove;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.context.impact.NewsKind;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link NewsMoveRepository}. It owns the tables {@code
 * news_move_switch} and {@code news_move_reading} (Flyway V81). Table {@code trade} belongs to the
 * execution module and is only read here, as in {@code JdbcRangeTrialRepository}.
 */
@Repository
public class JdbcNewsMoveRepository implements NewsMoveRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcNewsMoveRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Switch> findSwitch() {
    return jdbc.sql("SELECT enabled, parked_itself, changed_at FROM news_move_switch WHERE id = 1")
        .query((rs, n) ->
            new Switch(
                rs.getBoolean("enabled"),
                rs.getBoolean("parked_itself"),
                rs.getObject("changed_at", OffsetDateTime.class).toInstant()))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void save(Switch state) {
    jdbc.sql(
            """
            INSERT INTO news_move_switch (id, enabled, parked_itself, changed_at)
            VALUES (1, :enabled, :parked, :at)
            ON CONFLICT (id) DO UPDATE SET enabled = EXCLUDED.enabled,
                parked_itself = EXCLUDED.parked_itself, changed_at = EXCLUDED.changed_at
            """)
        .param("enabled", state.enabled())
        .param("parked", state.parkedItself())
        .param("at", utc(state.changedAt()))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void add(Reading r) {
    jdbc.sql(
            """
            INSERT INTO news_move_reading
                (released_at, kind, price_before, price_after, move_pct, traded, note)
            VALUES (:at, :kind, :before, :after, :move, :traded, :note)
            ON CONFLICT (released_at) DO NOTHING
            """)
        .param("at", utc(r.releasedAt()))
        .param("kind", r.kind().name())
        .param("before", r.priceBefore())
        .param("after", r.priceAfter())
        .param("move", r.movePct())
        .param("traded", r.traded())
        .param("note", r.note())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<Reading> latest(int limit) {
    return jdbc.sql(
            "SELECT released_at, kind, price_before, price_after, move_pct, traded, note"
                + " FROM news_move_reading ORDER BY released_at DESC LIMIT :limit")
        .param("limit", limit)
        .query((rs, n) ->
            new Reading(
                rs.getObject("released_at", OffsetDateTime.class).toInstant(),
                NewsKind.valueOf(rs.getString("kind")),
                rs.getBigDecimal("price_before"),
                rs.getBigDecimal("price_after"),
                rs.getBigDecimal("move_pct"),
                rs.getBoolean("traded"),
                rs.getString("note")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Results resultsSince(Instant since) {
    return jdbc.sql(
            """
            SELECT count(*) AS closed, count(*) FILTER (WHERE t.pnl > 0) AS won,
                   COALESCE(SUM(t.pnl), 0) AS money,
                   COALESCE(SUM(t.pnl / NULLIF(t.risk_amount, 0)), 0) AS r
            FROM trade t JOIN signal s ON s.analysis_run_id = t.decision_id
            WHERE s.setup_type = :type AND t.status = 'CLOSED' AND t.pnl IS NOT NULL
              AND t.venue = 'TESTNET' AND t.closed_at >= :since
            """)
        .param("type", SetupType.NEWS_FIRST_MOVE.name())
        .param("since", utc(since))
        .query((rs, n) ->
            new Results(
                rs.getInt("closed"),
                rs.getInt("won"),
                rs.getBigDecimal("money"),
                rs.getBigDecimal("r")))
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public boolean marketTaken(String symbol) {
    return jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM trade t WHERE t.symbol = :symbol AND t.status IN"
                + " ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN'))")
        .param("symbol", symbol)
        .query(Boolean.class)
        .single();
  }

  /** A moment as the database driver wants it. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
