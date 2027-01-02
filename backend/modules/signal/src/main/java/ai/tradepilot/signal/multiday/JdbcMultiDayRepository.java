package ai.tradepilot.signal.multiday;

import ai.tradepilot.analysis.judge.SetupType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link MultiDayRepository}. It owns the one-row table {@code
 * multi_day_switch} (Flyway V71), which exists so the trader's choice survives a restart. Table
 * {@code trade} belongs to the execution module and is only read here, as in {@code JdbcStopOuts}.
 */
@Repository
public class JdbcMultiDayRepository implements MultiDayRepository {

  /** Statuses of a trade that is running or may still fill. */
  private static final String LIVE =
      "t.status IN ('PLACING', 'UNCONFIRMED', 'WAITING_FOR_ENTRY', 'OPEN')";

  /** Trades with the signal that made them. */
  private static final String TRADES =
      " FROM trade t JOIN signal s ON s.analysis_run_id = t.decision_id WHERE s.setup_type = :type"
          + " AND ";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcMultiDayRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Boolean> findEnabled() {
    return jdbc.sql("SELECT enabled FROM multi_day_switch WHERE id = 1")
        .query(Boolean.class)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void saveEnabled(boolean enabled, Instant at) {
    jdbc.sql(
            """
            INSERT INTO multi_day_switch (id, enabled, changed_at) VALUES (1, :enabled, :at)
            ON CONFLICT (id) DO UPDATE SET enabled = EXCLUDED.enabled,
                changed_at = EXCLUDED.changed_at
            """)
        .param("enabled", enabled)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean marketTaken(String symbol) {
    return jdbc.sql(
            "SELECT EXISTS (SELECT 1 FROM trade t WHERE t.symbol = :symbol AND "
                + LIVE
                + " AND NOT EXISTS (SELECT 1 FROM signal s WHERE s.analysis_run_id = t.decision_id"
                + " AND s.setup_type = :trial))")
        .param("symbol", symbol)
        .param("trial", SetupType.RANGE_TRIAL.name())
        .query(Boolean.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public int open() {
    return jdbc.sql("SELECT count(*)" + TRADES + LIVE)
        .param("type", SetupType.MULTI_DAY_BREAKOUT.name())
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
        .param("type", SetupType.MULTI_DAY_BREAKOUT.name())
        .param("symbol", symbol)
        .query(OffsetDateTime.class)
        .optional()
        .map(OffsetDateTime::toInstant);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> lastSignal(String symbol) {
    return jdbc.sql(
            "SELECT r.decided_at FROM analysis_run r JOIN signal s ON s.analysis_run_id = r.id"
                + " WHERE s.setup_type = :type AND r.symbol = :symbol"
                + " ORDER BY r.decided_at DESC LIMIT 1")
        .param("type", SetupType.MULTI_DAY_BREAKOUT.name())
        .param("symbol", symbol)
        .query(OffsetDateTime.class)
        .optional()
        .map(OffsetDateTime::toInstant);
  }
}
