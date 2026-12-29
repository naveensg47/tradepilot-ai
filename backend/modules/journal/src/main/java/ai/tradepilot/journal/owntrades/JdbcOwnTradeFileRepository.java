package ai.tradepilot.journal.owntrades;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL implementation of {@link OwnTradeFileRepository} on table {@code own_trade_file}
 * (Flyway V80). The table exists so the trader can come back to the analysis, and so a better check
 * also works on files that were uploaded before it. Every query names the user.
 */
@Repository
public class JdbcOwnTradeFileRepository implements OwnTradeFileRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcOwnTradeFileRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public Map<HistoryFileKind, String> find(UUID userId) {
    Map<HistoryFileKind, String> files = new EnumMap<>(HistoryFileKind.class);
    jdbc.sql("SELECT kind, content FROM own_trade_file WHERE user_id = :user")
        .param("user", userId)
        .query(rs -> {
          files.put(HistoryFileKind.valueOf(rs.getString("kind")), rs.getString("content"));
        });
    return files;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void save(UUID userId, Map<HistoryFileKind, String> files, Instant at) {
    files.forEach((kind, content) ->
        jdbc.sql(
                "INSERT INTO own_trade_file (user_id, kind, content, uploaded_at)"
                    + " VALUES (:user, :kind, :content, :at)"
                    + " ON CONFLICT (user_id, kind) DO UPDATE SET content = EXCLUDED.content,"
                    + " uploaded_at = EXCLUDED.uploaded_at")
            .param("user", userId)
            .param("kind", kind.name())
            .param("content", content)
            .param("at", at.atOffset(ZoneOffset.UTC))
            .update());
  }

  /** {@inheritDoc} */
  @Override
  public void delete(UUID userId) {
    jdbc.sql("DELETE FROM own_trade_file WHERE user_id = :user").param("user", userId).update();
  }
}
