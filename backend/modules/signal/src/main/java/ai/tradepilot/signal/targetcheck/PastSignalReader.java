package ai.tradepilot.signal.targetcheck;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads past AI signals (tables {@code signal} and {@code analysis_run}) for the target check. */
@Repository
public class PastSignalReader {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public PastSignalReader(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Returns one instrument's signals whose candle opened in {@code [from, to)}, oldest first.
   *
   * @param symbol instrument symbol
   * @param from inclusive start
   * @param to exclusive end
   * @return the signals
   */
  public List<PastSignal> find(String symbol, Instant from, Instant to) {
    return jdbc.sql(
            """
            SELECT s.timeframe, COALESCE(s.style_timeframe,s.timeframe) AS hold_frame, r.candle_open_time, s.direction, s.entry_price, s.stop_price,
                   s.target1_price
              FROM signal s JOIN analysis_run r ON r.id = s.analysis_run_id
             WHERE s.symbol = :symbol AND r.candle_open_time >= :from
               AND r.candle_open_time < :to
             ORDER BY r.candle_open_time
            """)
        .param("symbol", symbol)
        .param("from", from.atOffset(ZoneOffset.UTC))
        .param("to", to.atOffset(ZoneOffset.UTC))
        .query((rs, row) ->
            new PastSignal(
                Timeframe.fromCode(rs.getString("timeframe")),
                Timeframe.fromCode(rs.getString("hold_frame")),
                rs.getObject("candle_open_time", OffsetDateTime.class).toInstant(),
                Direction.valueOf(rs.getString("direction")),
                rs.getBigDecimal("entry_price"),
                rs.getBigDecimal("stop_price"),
                rs.getBigDecimal("target1_price")))
        .list();
  }
}
