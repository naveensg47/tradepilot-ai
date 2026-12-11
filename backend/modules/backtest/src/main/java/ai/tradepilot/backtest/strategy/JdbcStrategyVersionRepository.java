package ai.tradepilot.backtest.strategy;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@link StrategyVersionRepository} over the {@code strategy_version} table. */
@Repository
public class JdbcStrategyVersionRepository implements StrategyVersionRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcStrategyVersionRepository.class);

  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final Clock clock;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the config column
   * @param clock time source
   */
  public JdbcStrategyVersionRepository(JdbcClient jdbc, JsonMapper json, Clock clock) {
    this.jdbc = jdbc;
    // Stored JSON outlives code: rows written before a number field existed have no value for it.
    // Read those as 0 (the records' documented "none") instead of failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
    this.clock = clock;
  }

  /** {@inheritDoc} Concurrent first uses of the same rules end with one row. */
  @Override
  public StrategyVersion findOrCreate(StrategyConfig config) {
    String fingerprint = config.fingerprint();
    int inserted =
        jdbc.sql(
                "INSERT INTO strategy_version (fingerprint, config, created_at)"
                    + " VALUES (:fp, CAST(:config AS JSONB), :created)"
                    + " ON CONFLICT (fingerprint) DO NOTHING")
            .param("fp", fingerprint)
            .param("config", json.writeValueAsString(config))
            .param("created", clock.instant().atOffset(ZoneOffset.UTC))
            .update();
    if (inserted > 0) {
      log.info("New strategy version {}", fingerprint);
    }
    return jdbc.sql("SELECT * FROM strategy_version WHERE fingerprint = :fp")
        .param("fp", fingerprint)
        .query(this::map)
        .single();
  }

  @Override
  public Optional<StrategyVersion> find(long id) {
    return jdbc.sql("SELECT * FROM strategy_version WHERE id = :id")
        .param("id", id)
        .query(this::map)
        .optional();
  }

  @Override
  public List<StrategyVersion> all() {
    return jdbc.sql("SELECT * FROM strategy_version ORDER BY id DESC").query(this::map).list();
  }

  /** Maps one row. */
  private StrategyVersion map(ResultSet rs, int row) throws SQLException {
    return new StrategyVersion(
        rs.getLong("id"),
        rs.getString("fingerprint"),
        json.readValue(rs.getString("config"), StrategyConfig.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
