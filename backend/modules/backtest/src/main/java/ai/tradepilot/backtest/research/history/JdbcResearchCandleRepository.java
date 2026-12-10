package ai.tradepilot.backtest.research.history;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link ResearchCandleRepository} over {@code research_candle} and {@code research_history}. */
@Repository
public class JdbcResearchCandleRepository implements ResearchCandleRepository {

  private static final String UPSERT_SQL =
      """
      INSERT INTO research_candle (symbol, timeframe, open_time, open, high, low, close, volume,
                                   source)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT (symbol, timeframe, open_time) DO UPDATE
        SET open = EXCLUDED.open, high = EXCLUDED.high, low = EXCLUDED.low,
            close = EXCLUDED.close, volume = EXCLUDED.volume, source = EXCLUDED.source
      """;

  private static final String RANGE_SQL =
      """
      SELECT symbol, timeframe, open_time, open, high, low, close, volume FROM research_candle
      WHERE symbol = ? AND timeframe = ? AND open_time >= ? AND open_time < ?
      ORDER BY open_time
      """;

  private static final String COVERAGE_SQL =
      """
      SELECT count(*) AS n, min(open_time) AS first, max(open_time) AS last FROM research_candle
      WHERE symbol = ? AND timeframe = ?
      """;

  private final JdbcTemplate jdbc;

  /**
   * @param jdbc database access
   */
  public JdbcResearchCandleRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public int upsertAll(List<Candle> candles, String source) {
    if (candles.isEmpty()) {
      return 0;
    }
    int[][] results =
        jdbc.batchUpdate(
            UPSERT_SQL,
            candles,
            1000,
            (ps, c) -> {
              ps.setString(1, c.symbol());
              ps.setString(2, c.timeframe().code());
              ps.setObject(3, utc(c.openTime()));
              ps.setBigDecimal(4, c.open());
              ps.setBigDecimal(5, c.high());
              ps.setBigDecimal(6, c.low());
              ps.setBigDecimal(7, c.close());
              ps.setBigDecimal(8, c.volume());
              ps.setString(9, source);
            });
    return Arrays.stream(results).flatMapToInt(Arrays::stream).map(Math::abs).sum();
  }

  @Override
  public List<Candle> findRange(String symbol, Timeframe timeframe, Instant from, Instant to) {
    return jdbc.query(
        RANGE_SQL,
        JdbcResearchCandleRepository::mapRow,
        symbol,
        timeframe.code(),
        utc(from),
        utc(to));
  }

  @Override
  public HistoryCoverage coverage(String symbol, Timeframe timeframe) {
    return jdbc.queryForObject(
        COVERAGE_SQL,
        (rs, row) ->
            new HistoryCoverage(
                symbol,
                timeframe.code(),
                rs.getLong("n"),
                instant(rs.getObject("first", OffsetDateTime.class)),
                instant(rs.getObject("last", OffsetDateTime.class))),
        symbol,
        timeframe.code());
  }

  @Override
  public Optional<Instant> requestedFrom(String symbol, Timeframe timeframe) {
    return jdbc
        .query(
            "SELECT requested_from FROM research_history WHERE symbol = ? AND timeframe = ?",
            (rs, row) -> rs.getObject(1, OffsetDateTime.class).toInstant(),
            symbol,
            timeframe.code())
        .stream()
        .findFirst();
  }

  @Override
  public void markRequested(
      String symbol, Timeframe timeframe, Instant requestedFrom, Instant syncedAt) {
    jdbc.update(
        """
        INSERT INTO research_history (symbol, timeframe, requested_from, synced_at)
        VALUES (?, ?, ?, ?)
        ON CONFLICT (symbol, timeframe) DO UPDATE
          SET requested_from = LEAST(research_history.requested_from, EXCLUDED.requested_from),
              synced_at = EXCLUDED.synced_at
        """,
        symbol,
        timeframe.code(),
        utc(requestedFrom),
        utc(syncedAt));
  }

  private static Candle mapRow(ResultSet rs, int row) throws SQLException {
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

  private static Instant instant(OffsetDateTime value) {
    return value == null ? null : value.toInstant();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
