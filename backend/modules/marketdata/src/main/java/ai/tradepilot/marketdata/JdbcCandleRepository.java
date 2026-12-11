package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL/TimescaleDB implementation of {@link CandleRepository}. Plain JDBC keeps batch inserts
 * into the hypertable fast and the SQL explicit.
 *
 * <p>Reads and writes table {@code candle}. Why that table exists is documented on {@link
 * ai.tradepilot.common.domain.Candle} and in the table's database comment (Flyway V3).
 */
@Repository
@ConditionalOnMarketDataEnabled
public class JdbcCandleRepository implements CandleRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcCandleRepository.class);

  private static final String UPSERT_SQL =
      """
      INSERT INTO candle (symbol, timeframe, open_time, open, high, low, close, volume)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT (symbol, timeframe, open_time) DO UPDATE
        SET open = EXCLUDED.open, high = EXCLUDED.high, low = EXCLUDED.low,
            close = EXCLUDED.close, volume = EXCLUDED.volume
      """;

  private static final String LATEST_SQL =
      "SELECT max(open_time) FROM candle WHERE symbol = ? AND timeframe = ?";

  private static final String EARLIEST_SQL =
      "SELECT min(open_time) FROM candle WHERE symbol = ? AND timeframe = ?";

  /** Newest N candles before a time, re-sorted oldest first by the outer query. */
  private static final String LATEST_N_SQL =
      """
      SELECT * FROM (
        SELECT symbol, timeframe, open_time, open, high, low, close, volume FROM candle
        WHERE symbol = ? AND timeframe = ? AND open_time < ?
        ORDER BY open_time DESC LIMIT ?
      ) newest ORDER BY open_time
      """;

  private static final String RANGE_SQL =
      """
      SELECT symbol, timeframe, open_time, open, high, low, close, volume FROM candle
      WHERE symbol = ? AND timeframe = ? AND open_time >= ? AND open_time < ?
      ORDER BY open_time
      """;

  private final JdbcTemplate jdbcTemplate;

  /**
   * @param jdbcTemplate template bound to the application data source
   */
  public JdbcCandleRepository(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  /** {@inheritDoc} */
  @Override
  public int upsertAll(List<Candle> candles) {
    if (candles.isEmpty()) {
      return 0;
    }
    int[][] results =
        jdbcTemplate.batchUpdate(UPSERT_SQL, candles, 500, JdbcCandleRepository::bind);
    int written = Arrays.stream(results).flatMapToInt(Arrays::stream).map(Math::abs).sum();
    log.debug("Upserted {} candle row(s)", written);
    return written;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> findLatestOpenTime(String symbol, Timeframe timeframe) {
    OffsetDateTime latest =
        jdbcTemplate.queryForObject(LATEST_SQL, OffsetDateTime.class, symbol, timeframe.code());
    return Optional.ofNullable(latest).map(OffsetDateTime::toInstant);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Instant> findEarliestOpenTime(String symbol, Timeframe timeframe) {
    OffsetDateTime earliest =
        jdbcTemplate.queryForObject(EARLIEST_SQL, OffsetDateTime.class, symbol, timeframe.code());
    return Optional.ofNullable(earliest).map(OffsetDateTime::toInstant);
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> findLatest(String symbol, Timeframe timeframe, Instant before, int limit) {
    return jdbcTemplate.query(
        LATEST_N_SQL, JdbcCandleRepository::mapRow, symbol, timeframe.code(), utc(before), limit);
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> findRange(String symbol, Timeframe timeframe, Instant from, Instant to) {
    return jdbcTemplate.query(
        RANGE_SQL, JdbcCandleRepository::mapRow, symbol, timeframe.code(), utc(from), utc(to));
  }

  /** Binds one candle to the upsert statement. */
  private static void bind(PreparedStatement ps, Candle candle) throws SQLException {
    ps.setString(1, candle.symbol());
    ps.setString(2, candle.timeframe().code());
    ps.setObject(3, utc(candle.openTime()));
    ps.setBigDecimal(4, candle.open());
    ps.setBigDecimal(5, candle.high());
    ps.setBigDecimal(6, candle.low());
    ps.setBigDecimal(7, candle.close());
    ps.setBigDecimal(8, candle.volume());
  }

  /** Maps one result row to a candle. */
  private static Candle mapRow(ResultSet rs, int rowNum) throws SQLException {
    return new Candle(
        rs.getString("symbol"),
        Timeframe.fromCode(rs.getString("timeframe")),
        rs.getObject("open_time", OffsetDateTime.class).toInstant(),
        rs.getBigDecimal("open"),
        rs.getBigDecimal("high"),
        rs.getBigDecimal("low"),
        rs.getBigDecimal("close"),
        rs.getBigDecimal("volume"));
  }

  /** Converts an instant to a UTC {@link OffsetDateTime} for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<String> findSource(String symbol, Timeframe timeframe) {
    List<String> rows =
        jdbcTemplate.queryForList(
            "SELECT source FROM candle_feed WHERE symbol = ? AND timeframe = ?",
            String.class,
            symbol,
            timeframe.code());
    return rows.stream().findFirst();
  }

  /** {@inheritDoc} */
  @Override
  public void saveSource(String symbol, Timeframe timeframe, String source) {
    jdbcTemplate.update(
        """
        INSERT INTO candle_feed (symbol, timeframe, source, changed_at) VALUES (?, ?, ?, now())
        ON CONFLICT (symbol, timeframe) DO UPDATE SET source = EXCLUDED.source, changed_at = now()
        """,
        symbol,
        timeframe.code(),
        source);
    log.info("Stored {} {} candles now come from {}", symbol, timeframe.code(), source);
  }
}
