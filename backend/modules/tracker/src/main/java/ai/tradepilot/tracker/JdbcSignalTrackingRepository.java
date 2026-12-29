package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.levels.TradeLevels;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * JDBC implementation of {@link SignalTrackingRepository}. The tracker keys signals by their
 * decision id ({@code signal.analysis_run_id}), the id the API and the UI already use.
 */
@Repository
public class JdbcSignalTrackingRepository implements SignalTrackingRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcSignalTrackingRepository.class);

  private static final String SELECT_OPEN =
      """
      SELECT s.analysis_run_id, s.symbol, s.timeframe, COALESCE(s.style_timeframe,s.timeframe) AS hold_frame, r.candle_open_time, s.direction,
        s.entry_price, s.stop_price, s.target1_price, s.target2_price, s.target3_price,
        s.risk_per_unit, s.reward_to_risk, s.opposing_level, s.status, s.best_target,
        s.activated_at, s.max_favourable_r, s.max_adverse_r,
        COALESCE((SELECT max(e.occurred_at) FROM signal_event e WHERE e.signal_id = s.id),
          r.decided_at) AS checked_until
      FROM signal s JOIN analysis_run r ON r.id = s.analysis_run_id
      WHERE s.status IN ('NEW', 'ACTIVE')
      ORDER BY s.created_at
      """;

  private static final String SELECT_TO_RECHECK =
      """
      SELECT s.analysis_run_id, s.symbol, s.timeframe, COALESCE(s.style_timeframe,s.timeframe) AS hold_frame, r.candle_open_time, s.direction,
        s.entry_price, s.stop_price, s.target1_price, s.target2_price, s.target3_price,
        s.risk_per_unit, s.reward_to_risk, s.opposing_level, s.status, s.best_target,
        s.activated_at, s.closed_at, s.exit_price, s.result_r, s.max_favourable_r, s.max_adverse_r,
        r.decided_at AS checked_until
      FROM signal_recheck c JOIN signal s ON s.id = c.signal_id
        JOIN analysis_run r ON r.id = s.analysis_run_id
      WHERE c.rechecked_at IS NULL AND s.status NOT IN ('NEW', 'ACTIVE')
      ORDER BY s.id LIMIT :limit
      """;

  /** Keeps the tracking columns and steps as they are now, before a correction. */
  private static final String KEEP_FIRST_RESULT =
      """
      UPDATE signal_recheck c SET rechecked_at = :at, first_result = jsonb_build_object(
          'status', s.status, 'best_target', s.best_target, 'activated_at', s.activated_at,
          'closed_at', s.closed_at, 'exit_price', s.exit_price, 'result_r', s.result_r,
          'max_favourable_r', s.max_favourable_r, 'max_adverse_r', s.max_adverse_r,
          'events', (SELECT jsonb_agg(jsonb_build_object('type', e.event_type, 'price', e.price,
              'at', e.occurred_at, 'source', e.source) ORDER BY e.id)
            FROM signal_event e WHERE e.signal_id = s.id))
      FROM signal s WHERE s.id = c.signal_id AND s.analysis_run_id = :decisionId
      """;

  private static final String UPDATE =
      """
      UPDATE signal SET status = :status, best_target = :best, activated_at = :activatedAt,
        closed_at = :closedAt, exit_price = :exit, result_r = :resultR,
        max_favourable_r = :mfe, max_adverse_r = :mae
      WHERE analysis_run_id = :decisionId
      """;

  private static final String INSERT_EVENT =
      """
      INSERT INTO signal_event (signal_id, event_type, price, occurred_at, source)
      SELECT id, :type, :price, :at, :source FROM signal WHERE analysis_run_id = :decisionId
      """;

  private final NamedParameterJdbcTemplate jdbc;

  /**
   * @param jdbc named-parameter JDBC template
   */
  public JdbcSignalTrackingRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<TrackedSignal> findOpen() {
    return jdbc.query(SELECT_OPEN, this::map);
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void save(PaperTradeRules.Progress progress) {
    TrackedSignal s = progress.signal();
    SignalTracking t = s.tracking();
    jdbc.update(
        UPDATE,
        new MapSqlParameterSource()
            .addValue("decisionId", s.decisionId())
            .addValue("status", t.status().name())
            .addValue("best", t.bestTarget())
            .addValue("activatedAt", utc(t.activatedAt()))
            .addValue("closedAt", utc(t.closedAt()))
            .addValue("exit", t.exitPrice())
            .addValue("resultR", t.resultR())
            .addValue("mfe", t.maxFavourableR())
            .addValue("mae", t.maxAdverseR()));
    for (SignalEvent e : progress.events()) {
      jdbc.update(
          INSERT_EVENT,
          new MapSqlParameterSource()
              .addValue("decisionId", s.decisionId())
              .addValue("type", e.type().name())
              .addValue("price", e.price())
              .addValue("at", utc(e.at()))
              .addValue("source", e.source().name()));
    }
    log.debug(
        "Stored {} step(s) for signal {}: {}",
        progress.events().size(),
        s.decisionId(),
        t.status());
  }

  /** {@inheritDoc} */
  @Override
  public List<SignalEvent> findEvents(long decisionId) {
    return jdbc.query(
        """
        SELECT e.event_type, e.price, e.occurred_at, e.source
        FROM signal_event e JOIN signal s ON s.id = e.signal_id
        WHERE s.analysis_run_id = :decisionId ORDER BY e.occurred_at, e.id
        """,
        new MapSqlParameterSource("decisionId", decisionId),
        (rs, i) ->
            new SignalEvent(
                SignalEventType.valueOf(rs.getString("event_type")),
                rs.getBigDecimal("price"),
                instant(rs, "occurred_at"),
                PriceSource.valueOf(rs.getString("source"))));
  }

  /** {@inheritDoc} */
  @Override
  public List<Recheck> findToRecheck(int limit) {
    return jdbc.query(
        SELECT_TO_RECHECK,
        new MapSqlParameterSource("limit", limit),
        (rs, i) -> {
          TrackedSignal row = map(rs, i);
          SignalTracking stored =
              new SignalTracking(
                  row.tracking().status(),
                  row.tracking().bestTarget(),
                  row.tracking().activatedAt(),
                  instant(rs, "closed_at"),
                  rs.getBigDecimal("exit_price"),
                  rs.getBigDecimal("result_r"),
                  row.tracking().maxFavourableR(),
                  row.tracking().maxAdverseR());
          return new Recheck(row.with(SignalTracking.created(), row.checkedUntil()), stored);
        });
  }

  /** {@inheritDoc} */
  @Override
  public void markRechecked(long decisionId, Instant at) {
    jdbc.update(
        """
        UPDATE signal_recheck c SET rechecked_at = :at
        FROM signal s WHERE s.id = c.signal_id AND s.analysis_run_id = :decisionId
        """,
        new MapSqlParameterSource("decisionId", decisionId).addValue("at", utc(at)));
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void correct(PaperTradeRules.Progress progress, Instant at) {
    MapSqlParameterSource key =
        new MapSqlParameterSource("decisionId", progress.signal().decisionId())
            .addValue("at", utc(at));
    jdbc.update(KEEP_FIRST_RESULT, key);
    jdbc.update(
        "DELETE FROM signal_event e USING signal s"
            + " WHERE s.id = e.signal_id AND s.analysis_run_id = :decisionId",
        key);
    save(progress);
  }

  /** Maps one signal row, without how it ended. */
  private TrackedSignal map(ResultSet rs, int rowNum) throws SQLException {
    TradeLevels levels =
        new TradeLevels(
            rs.getBigDecimal("entry_price"),
            rs.getBigDecimal("stop_price"),
            rs.getBigDecimal("target1_price"),
            rs.getBigDecimal("target2_price"),
            rs.getBigDecimal("target3_price"),
            rs.getBigDecimal("risk_per_unit"),
            rs.getBigDecimal("reward_to_risk"),
            rs.getBigDecimal("opposing_level"));
    SignalTracking tracking =
        new SignalTracking(
            SignalStatus.valueOf(rs.getString("status")),
            rs.getInt("best_target"),
            instant(rs, "activated_at"),
            null,
            null,
            null,
            rs.getBigDecimal("max_favourable_r"),
            rs.getBigDecimal("max_adverse_r"));
    return new TrackedSignal(
        rs.getLong("analysis_run_id"),
        rs.getString("symbol"),
        Timeframe.fromCode(rs.getString("timeframe")),
        Timeframe.fromCode(rs.getString("hold_frame")),
        instant(rs, "candle_open_time"),
        Direction.valueOf(rs.getString("direction")),
        levels,
        tracking,
        instant(rs, "checked_until"));
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Converts an instant to the type the JDBC driver binds to TIMESTAMPTZ. */
  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
