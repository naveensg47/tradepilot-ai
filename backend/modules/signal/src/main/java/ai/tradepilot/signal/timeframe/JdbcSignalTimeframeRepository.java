package ai.tradepilot.signal.timeframe;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation of {@link SignalTimeframeRepository} with plain JDBC (ADR-0010). */
@Repository
public class JdbcSignalTimeframeRepository implements SignalTimeframeRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcSignalTimeframeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Map<String, SignalTimeframeChoice> findAll() {
    return jdbc
        .sql("SELECT symbol, timeframe, changed_at FROM signal_timeframe")
        .query((rs, row) ->
            new SignalTimeframeChoice(
                rs.getString("symbol"),
                Timeframe.fromCode(rs.getString("timeframe")),
                rs.getObject("changed_at", OffsetDateTime.class).toInstant()))
        .list()
        .stream()
        .collect(Collectors.toMap(SignalTimeframeChoice::symbol, Function.identity()));
  }

  /** {@inheritDoc} */
  @Override
  public void save(String symbol, Timeframe timeframe, UUID changedBy, Instant at) {
    jdbc.sql(
            """
            INSERT INTO signal_timeframe (symbol, timeframe, changed_by, changed_at)
            VALUES (:symbol, :timeframe, :user, :at)
            ON CONFLICT (symbol) DO UPDATE
              SET timeframe = :timeframe, changed_by = :user, changed_at = :at
            """)
        .param("symbol", symbol)
        .param("timeframe", timeframe.code())
        .param("user", changedBy)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
