package ai.tradepilot.signal.levelcalls;

import ai.tradepilot.analysis.levels.LevelCall;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * PostgreSQL implementation of {@link LevelCallRepository}. Only the calls are read out of the
 * verdict's JSON, not the whole decision, because every AI read asks for a week of them.
 */
@Repository
public class JdbcLevelCallRepository implements LevelCallRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc client bound to the application data source
   * @param json JSON mapper for the verdict's calls
   */
  public JdbcLevelCallRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public List<MadeLevelCall> findSince(String symbol, Instant since) {
    List<MadeLevelCall> found = new ArrayList<>();
    jdbc.sql(
            """
            SELECT id, decided_at, (ai_judgement -> 'levelCalls')::text AS calls
              FROM analysis_run
             WHERE symbol = :symbol AND decided_at >= :since
               AND jsonb_typeof(ai_judgement -> 'levelCalls') = 'array'
             ORDER BY decided_at, id
            """)
        .param("symbol", symbol)
        .param("since", since.atOffset(ZoneOffset.UTC))
        .query(rs -> {
          long id = rs.getLong("id");
          Instant at = rs.getObject("decided_at", OffsetDateTime.class).toInstant();
          for (LevelCall call : json.readValue(rs.getString("calls"), LevelCall[].class)) {
            found.add(new MadeLevelCall(id, symbol, at, call));
          }
        });
    return found;
  }
}
