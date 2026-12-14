package ai.tradepilot.journal.notes;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link TradeNoteRepository} on table {@code trade_note} (Flyway
 * V32). Why the table exists is on {@link TradeNote}.
 */
@Repository
public class JdbcTradeNoteRepository implements TradeNoteRepository {

  private static final String COLUMNS = "trade_id, note, tags, updated_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcTradeNoteRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public boolean ownsTrade(UUID userId, long tradeId) {
    return jdbc.sql("SELECT count(*) FROM trade WHERE id = :id AND user_id = :user")
            .param("id", tradeId)
            .param("user", userId)
            .query(Integer.class)
            .single()
        > 0;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<TradeNote> find(UUID userId, long tradeId) {
    return jdbc.sql(
            "SELECT " + COLUMNS + " FROM trade_note WHERE trade_id = :id AND user_id = :user")
        .param("id", tradeId)
        .param("user", userId)
        .query(JdbcTradeNoteRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeNote> findAll(UUID userId, List<Long> tradeIds) {
    if (tradeIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            "SELECT " + COLUMNS + " FROM trade_note WHERE user_id = :user AND trade_id IN (:ids)")
        .param("user", userId)
        .param("ids", tradeIds)
        .query(JdbcTradeNoteRepository::mapRow)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void save(UUID userId, TradeNote note) {
    jdbc.sql(
            "INSERT INTO trade_note (trade_id, user_id, note, tags, updated_at)"
                + " VALUES (:id, :user, :note, :tags, :at)"
                + " ON CONFLICT (trade_id) DO UPDATE SET note = EXCLUDED.note,"
                + " tags = EXCLUDED.tags, updated_at = EXCLUDED.updated_at"
                + " WHERE trade_note.user_id = EXCLUDED.user_id")
        .param("id", note.tradeId())
        .param("user", userId)
        .param("note", note.note())
        .param("tags", note.tags().toArray(String[]::new))
        .param("at", note.updatedAt().atOffset(ZoneOffset.UTC))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void delete(UUID userId, long tradeId) {
    jdbc.sql("DELETE FROM trade_note WHERE trade_id = :id AND user_id = :user")
        .param("id", tradeId)
        .param("user", userId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeNote> changedSince(UUID userId, Instant since, int limit) {
    return jdbc.sql(
            "SELECT "
                + COLUMNS
                + " FROM trade_note WHERE user_id = :user AND updated_at >= :since"
                + " ORDER BY updated_at DESC LIMIT :limit")
        .param("user", userId)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .param("limit", limit)
        .query(JdbcTradeNoteRepository::mapRow)
        .list();
  }

  /** Maps one row. */
  private static TradeNote mapRow(ResultSet rs, int rowNum) throws SQLException {
    Array tags = rs.getArray("tags");
    return new TradeNote(
        rs.getLong("trade_id"),
        rs.getString("note"),
        tags == null ? List.of() : Arrays.asList((String[]) tags.getArray()),
        rs.getObject("updated_at", OffsetDateTime.class).toInstant());
  }
}
