package ai.tradepilot.signal.rangetrial;

import ai.tradepilot.analysis.judge.SetupType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link RangeTrialRepository}. It owns the one-row table {@code
 * range_trial_switch} (Flyway V78), which exists so parking the trial survives a restart. Table
 * {@code trade} belongs to the execution module and is only read here, as in {@code
 * JdbcMultiDayRepository}.
 */
@Repository
public class JdbcRangeTrialRepository implements RangeTrialRepository {

  /** Statuses of a trade that is running or may still fill. */
  private static final String LIVE =
      "t.status IN ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN')";

  /** The trial's trades, found by the signal that made them. */
  private static final String TRADES =
      " FROM trade t JOIN signal s ON s.analysis_run_id = t.decision_id WHERE s.setup_type = :type"
          + " AND ";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcRangeTrialRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Switch> findSwitch() {
    return jdbc.sql(
            "SELECT enabled, parked_itself, changed_at FROM range_trial_switch WHERE id = 1")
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
            INSERT INTO range_trial_switch (id, enabled, parked_itself, changed_at)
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
            "SELECT count(*) AS closed, count(*) FILTER (WHERE t.pnl > 0) AS won,"
                + " COALESCE(SUM(t.pnl), 0) AS money,"
                + " COALESCE(SUM(t.pnl / NULLIF(t.risk_amount, 0)), 0) AS r"
                + TRADES
                + "t.status = 'CLOSED' AND t.pnl IS NOT NULL AND t.venue = 'TESTNET'"
                + " AND t.closed_at >= :since")
        .param("type", SetupType.RANGE_TRIAL.name())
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
            "SELECT EXISTS (SELECT 1 FROM trade t WHERE t.symbol = :symbol AND " + LIVE + ")")
        .param("symbol", symbol)
        .query(Boolean.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public int open() {
    return jdbc.sql("SELECT count(*)" + TRADES + LIVE)
        .param("type", SetupType.RANGE_TRIAL.name())
        .query(Integer.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> lastClosed(String symbol) {
    return jdbc.sql(
            "SELECT t.closed_at"
                + TRADES
                + "t.symbol = :symbol AND t.closed_at IS NOT NULL ORDER BY t.closed_at DESC LIMIT 1")
        .param("type", SetupType.RANGE_TRIAL.name())
        .param("symbol", symbol)
        .query(OffsetDateTime.class)
        .optional()
        .map(OffsetDateTime::toInstant);
  }

  /** A moment as the database driver wants it. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
