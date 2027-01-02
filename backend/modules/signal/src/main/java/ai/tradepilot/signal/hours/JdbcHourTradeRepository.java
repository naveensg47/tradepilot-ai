package ai.tradepilot.signal.hours;

import ai.tradepilot.analysis.judge.SetupType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link HourTradeRepository}. It owns the table {@code
 * hour_trade_switch} (Flyway V92). Table {@code trade} belongs to the execution module and is only
 * read here, as in {@code JdbcRangeTrialRepository}.
 */
@Repository
public class JdbcHourTradeRepository implements HourTradeRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcHourTradeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Switch> findSwitch() {
    return jdbc.sql("SELECT enabled, parked_itself, changed_at FROM hour_trade_switch WHERE id = 1")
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
            INSERT INTO hour_trade_switch (id, enabled, parked_itself, changed_at)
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
        .param("type", SetupType.GOLD_NIGHT_RETURN.name())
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
