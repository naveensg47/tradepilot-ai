package ai.tradepilot.indexes;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation; owns table {@code index_candle} (Flyway V89). */
@Repository
public class JdbcCandleArchive implements CandleArchive {

  private static final int BATCH = 500;

  private final JdbcTemplate jdbc;

  /**
   * @param jdbc database access with batches
   */
  public JdbcCandleArchive(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> load(String feedSymbol, CandleInterval interval) {
    return jdbc.query(
        "SELECT * FROM index_candle WHERE symbol = ? AND interval = ? ORDER BY start",
        (rs, n) ->
            new Candle(
                rs.getObject("start", OffsetDateTime.class).toInstant(),
                rs.getDouble("open"),
                rs.getDouble("high"),
                rs.getDouble("low"),
                rs.getDouble("close")),
        feedSymbol,
        interval.code());
  }

  /** {@inheritDoc} */
  @Override
  public void keep(String feedSymbol, CandleInterval interval, List<Candle> candles) {
    jdbc.batchUpdate(
        """
        INSERT INTO index_candle (symbol, interval, start, open, high, low, close)
        VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
        """,
        candles,
        BATCH,
        (ps, c) -> {
          ps.setString(1, feedSymbol);
          ps.setString(2, interval.code());
          ps.setObject(3, c.start().atOffset(ZoneOffset.UTC));
          ps.setDouble(4, c.open());
          ps.setDouble(5, c.high());
          ps.setDouble(6, c.low());
          ps.setDouble(7, c.close());
        });
  }
}
