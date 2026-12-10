package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation of {@link TradingStyleRepository} with plain JDBC (ADR-0010). */
@Repository
public class JdbcTradingStyleRepository implements TradingStyleRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradingStyleRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Map<String, StyleChoice> findAll() {
    return jdbc
        .sql("SELECT symbol, style, changed_at FROM trading_style")
        .query((rs, row) ->
            new StyleChoice(
                rs.getString("symbol"),
                TradingStyle.valueOf(rs.getString("style")),
                rs.getObject("changed_at", OffsetDateTime.class).toInstant()))
        .list()
        .stream()
        .collect(Collectors.toMap(StyleChoice::symbol, Function.identity()));
  }

  /** {@inheritDoc} */
  @Override
  public void save(String symbol, TradingStyle style, UUID changedBy, Instant at) {
    jdbc.sql(
            """
            INSERT INTO trading_style (symbol, style, changed_by, changed_at)
            VALUES (:symbol, :style, :user, :at)
            ON CONFLICT (symbol) DO UPDATE
              SET style = :style, changed_by = :user, changed_at = :at
            """)
        .param("symbol", symbol)
        .param("style", style.name())
        .param("user", changedBy)
        .param("at", at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
