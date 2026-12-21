package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation of {@link ReadyTradeRepository} with plain JDBC (ADR-0010). */
@Repository
public class JdbcReadyTradeRepository implements ReadyTradeRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcReadyTradeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public ArmedTrade save(ArmedTrade t) {
    ReadyTrade r = t.idea();
    long id =
        jdbc.sql(
                """
                INSERT INTO ready_trade (symbol, source_decision_id, direction, setup_type,
                  conviction, trigger_price, stop_price, target1_price, target2_price,
                  target3_price, atr, price_at_arming, reason, created_at, expires_at, trading_style)
                VALUES (:symbol, :source, :direction, :setup, :conviction, :trigger, :stop, :t1,
                  :t2, :t3, :atr, :price, :reason, :created, :expires, :style)
                RETURNING id
                """)
            .param("symbol", t.symbol())
            .param("source", t.sourceDecisionId())
            .param("direction", r.direction().name())
            .param("setup", r.setupType().name())
            .param("conviction", t.conviction())
            .param("trigger", BigDecimal.valueOf(r.trigger()))
            .param("stop", BigDecimal.valueOf(r.stop()))
            .param("t1", BigDecimal.valueOf(r.target1()))
            .param("t2", BigDecimal.valueOf(r.target2()))
            .param("t3", BigDecimal.valueOf(r.target3()))
            .param("atr", BigDecimal.valueOf(t.atr()))
            .param("price", BigDecimal.valueOf(t.priceAtArming()))
            .param("reason", r.reason())
            .param("created", utc(t.createdAt()))
            .param("expires", utc(t.expiresAt()))
            .param("style", r.style() == null ? null : r.style().name(), Types.VARCHAR)
            .query(Long.class)
            .single();
    return t.withId(id);
  }

  /** {@inheritDoc} */
  @Override
  public List<ArmedTrade> findWaiting() {
    return jdbc.sql("SELECT * FROM ready_trade WHERE status = 'WAITING' ORDER BY id")
        .query((rs, row) -> {
          Instant created = rs.getObject("created_at", OffsetDateTime.class).toInstant();
          Instant expires = rs.getObject("expires_at", OffsetDateTime.class).toInstant();
          ReadyTrade idea =
              new ReadyTrade(
                  Direction.valueOf(rs.getString("direction")),
                  SetupType.valueOf(rs.getString("setup_type")),
                  rs.getInt("conviction"),
                  rs.getDouble("trigger_price"),
                  rs.getDouble("stop_price"),
                  rs.getDouble("target1_price"),
                  rs.getDouble("target2_price"),
                  rs.getDouble("target3_price"),
                  (int) Math.max(5, java.time.Duration.between(created, expires).toMinutes()),
                  rs.getString("reason"),
                  styleOf(rs.getString("trading_style")));
          return new ArmedTrade(
              rs.getLong("id"),
              rs.getString("symbol"),
              rs.getLong("source_decision_id"),
              idea,
              rs.getInt("conviction"),
              rs.getDouble("atr"),
              rs.getDouble("price_at_arming"),
              created,
              expires);
        })
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public boolean close(long id, ReadyTradeStatus status, String detail, Instant at) {
    return jdbc.sql(
                """
                UPDATE ready_trade SET status = :status, closed_detail = :detail, closed_at = :at
                WHERE id = :id AND status = 'WAITING'
                """)
            .param("status", status.name())
            .param("detail", detail)
            .param("at", utc(at))
            .param("id", id)
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public int markUnacted(Instant firedBefore, String note) {
    return jdbc.sql(
            """
            UPDATE ready_trade SET closed_detail = concat_ws(' ', closed_detail, :note)
            WHERE status = 'FIRED' AND fired_decision_id IS NULL AND closed_at < :before
              AND position(:note IN coalesce(closed_detail, '')) = 0
            """)
        .param("note", note)
        .param("before", utc(firedBefore))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean markUnacted(long id, String note) {
    return jdbc.sql(
                """
                UPDATE ready_trade SET closed_detail = concat_ws(' ', closed_detail, :note)
                WHERE id = :id AND status = 'FIRED' AND fired_decision_id IS NULL
                """)
            .param("note", note)
            .param("id", id)
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public void linkDecision(long id, long decisionId) {
    jdbc.sql("UPDATE ready_trade SET fired_decision_id = :decision WHERE id = :id")
        .param("decision", decisionId)
        .param("id", id)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<ArmedTrade> saveReEntry(
      ArmedTrade t, long stoppedTradeId, String detail, Instant at) {
    ReadyTrade r = t.idea();
    return jdbc.sql(
            """
            INSERT INTO ready_trade (symbol, source_decision_id, direction, setup_type,
              conviction, trigger_price, stop_price, target1_price, target2_price,
              target3_price, atr, price_at_arming, reason, created_at, expires_at, status,
              closed_at, closed_detail, re_entry_of_trade, trading_style)
            VALUES (:symbol, :source, :direction, :setup, :conviction, :trigger, :stop, :t1,
              :t2, :t3, :atr, :price, :reason, :created, :expires, 'FIRED', :at, :detail,
              :stopped, :style)
            ON CONFLICT (re_entry_of_trade) DO NOTHING
            RETURNING id
            """)
        .param("symbol", t.symbol())
        .param("source", t.sourceDecisionId())
        .param("direction", r.direction().name())
        .param("setup", r.setupType().name())
        .param("conviction", t.conviction())
        .param("trigger", BigDecimal.valueOf(r.trigger()))
        .param("stop", BigDecimal.valueOf(r.stop()))
        .param("t1", BigDecimal.valueOf(r.target1()))
        .param("t2", BigDecimal.valueOf(r.target2()))
        .param("t3", BigDecimal.valueOf(r.target3()))
        .param("atr", BigDecimal.valueOf(t.atr()))
        .param("price", BigDecimal.valueOf(t.priceAtArming()))
        .param("reason", r.reason())
        .param("created", utc(t.createdAt()))
        .param("expires", utc(t.expiresAt()))
        .param("style", r.style() == null ? null : r.style().name(), Types.VARCHAR)
        .param("at", utc(at))
        .param("detail", detail)
        .param("stopped", stoppedTradeId)
        .query(Long.class)
        .optional()
        .map(t::withId);
  }

  /** The stored trade type, or {@code null} on rows from before trade types (ADR-0114). */
  private static TradingStyle styleOf(String stored) {
    return stored == null ? null : TradingStyle.valueOf(stored);
  }

  /** An instant as a UTC timestamp for PostgreSQL. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
