package ai.tradepilot.indexes;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL implementation; owns table {@code index_suggestion} (Flyway V86). */
@Repository
public class JdbcIndexSuggestionRepository implements IndexSuggestionRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcIndexSuggestionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<IndexSuggestion> add(IndexSuggestion s) {
    return jdbc.sql(
            """
            INSERT INTO index_suggestion (market, signal_day, side, state, stop_points,
                target_points, lot_size, created_at)
            VALUES (:market, :day, :side, :state, :stop, :target, :lot, :at)
            ON CONFLICT (market, signal_day) DO NOTHING RETURNING *
            """)
        .param("market", s.market())
        .param("day", s.signalDay())
        .param("side", s.side().name())
        .param("state", s.state().name())
        .param("stop", s.stopPoints())
        .param("target", s.targetPoints())
        .param("lot", s.lotSize())
        .param("at", s.createdAt().atOffset(ZoneOffset.UTC))
        .query(JdbcIndexSuggestionRepository::row)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void update(IndexSuggestion s) {
    jdbc.sql(
            """
            UPDATE index_suggestion SET state = :state, entry_day = :entryDay, entry = :entry,
                exit_day = :exitDay, exit = :exit, cost_points = :costs WHERE id = :id
            """)
        .param("state", s.state().name())
        .param("entryDay", s.entryDay())
        .param("entry", s.entry())
        .param("exitDay", s.exitDay())
        .param("exit", s.exit())
        .param("costs", s.costPoints())
        .param("id", s.id())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<IndexSuggestion> live(String market) {
    return jdbc.sql(
            "SELECT * FROM index_suggestion WHERE market = :market AND state IN ('WAITING',"
                + " 'RUNNING')")
        .param("market", market)
        .query(JdbcIndexSuggestionRepository::row)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<IndexSuggestion> all() {
    return jdbc.sql("SELECT * FROM index_suggestion ORDER BY signal_day DESC, id DESC")
        .query(JdbcIndexSuggestionRepository::row)
        .list();
  }

  /** Maps one row. */
  private static IndexSuggestion row(ResultSet rs, int n) throws SQLException {
    return new IndexSuggestion(
        rs.getLong("id"),
        rs.getString("market"),
        rs.getObject("signal_day", LocalDate.class),
        Side.valueOf(rs.getString("side")),
        IndexSuggestion.State.valueOf(rs.getString("state")),
        rs.getBigDecimal("stop_points"),
        rs.getBigDecimal("target_points"),
        rs.getInt("lot_size"),
        rs.getObject("entry_day", LocalDate.class),
        rs.getBigDecimal("entry"),
        rs.getObject("exit_day", LocalDate.class),
        rs.getBigDecimal("exit"),
        rs.getBigDecimal("cost_points"),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
