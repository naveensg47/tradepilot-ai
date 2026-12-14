package ai.tradepilot.backtest.mapreplay;

import ai.tradepilot.common.domain.Direction;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation of {@link ReplayIdeaSource}; reads {@code ready_trade} only. */
@Repository
public class JdbcReplayIdeaSource implements ReplayIdeaSource {

  /** Detail the live no-chase rule stores on an idea it drops (ADR-0061). */
  static final String CHASE_DETAIL = "%not chasing%";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcReplayIdeaSource(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<ReplayIdea> ideas(Instant since) {
    return jdbc.sql(
            """
            SELECT id, symbol, direction, setup_type, conviction, trigger_price, stop_price,
                   target1_price, target2_price, target3_price, atr, created_at, expires_at,
                   status, closed_at,
                   (status = 'EXPIRED' AND closed_detail LIKE :chase) AS chased
              FROM ready_trade
             WHERE created_at >= :since AND status <> 'WAITING' AND re_entry_of_trade IS NULL
             ORDER BY created_at, id
            """)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .param("chase", CHASE_DETAIL)
        .query(JdbcReplayIdeaSource::mapRow)
        .list();
  }

  /** Maps one row. */
  private static ReplayIdea mapRow(ResultSet rs, int rowNum) throws SQLException {
    OffsetDateTime closed = rs.getObject("closed_at", OffsetDateTime.class);
    return new ReplayIdea(
        rs.getLong("id"),
        rs.getString("symbol"),
        Direction.valueOf(rs.getString("direction")),
        rs.getString("setup_type"),
        rs.getInt("conviction"),
        rs.getDouble("trigger_price"),
        rs.getDouble("stop_price"),
        rs.getDouble("target1_price"),
        rs.getDouble("target2_price"),
        rs.getDouble("target3_price"),
        rs.getDouble("atr"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
        rs.getString("status"),
        closed == null ? null : closed.toInstant(),
        rs.getBoolean("chased"));
  }
}
