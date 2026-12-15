package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@link AdoptedStrategyRepository} over the {@code adopted_strategy} table. */
@Repository
public class JdbcAdoptedStrategyRepository implements AdoptedStrategyRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the strategy column
   */
  public JdbcAdoptedStrategyRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Stored JSON outlives code: rows written before a number field existed have no value for it.
    // Read those as 0 (the records' documented "none") instead of failing the whole read.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  @Override
  public AdoptedStrategy save(
      UUID userId, long searchId, CandidateResult candidate, String playbookId, Instant adoptedAt) {
    long id =
        jdbc.sql(
                "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, search_id,"
                    + " strategy, adopted_at, regime, playbook_id) VALUES (:user, :symbol, :style,"
                    + " :candidate, :search, CAST(:strategy AS JSONB), :at, :regime, :playbook)"
                    + " RETURNING id")
            .param("user", userId)
            .param("symbol", candidate.symbol())
            .param("style", candidate.style().name())
            .param("candidate", candidate.id())
            .param("search", searchId)
            .param("strategy", json.writeValueAsString(candidate))
            .param("at", utc(adoptedAt))
            .param("regime", candidate.regime() == null ? null : candidate.regime().name())
            .param("playbook", playbookId)
            .query(Long.class)
            .single();
    return AdoptionService.toAdopted(id, candidate, adoptedAt, playbookId);
  }

  @Override
  public int retireActive(UUID userId, String symbol, TradingStyle style, Instant at) {
    return jdbc.sql(
            "UPDATE adopted_strategy SET retired_at = :at WHERE user_id = :user AND symbol ="
                + " :symbol AND style = :style AND retired_at IS NULL")
        .param("at", utc(at))
        .param("user", userId)
        .param("symbol", symbol)
        .param("style", style.name())
        .update();
  }

  @Override
  public boolean retire(UUID userId, long id, Instant at) {
    return jdbc.sql(
                "UPDATE adopted_strategy SET retired_at = :at WHERE user_id = :user AND"
                    + " retired_at IS NULL AND (id = :id OR playbook_id = (SELECT playbook_id FROM"
                    + " adopted_strategy WHERE id = :id AND user_id = :user AND retired_at IS"
                    + " NULL))")
            .param("at", utc(at))
            .param("id", id)
            .param("user", userId)
            .update()
        >= 1;
  }

  @Override
  public List<AdoptedStrategy> active(UUID userId) {
    return jdbc.sql(
            "SELECT id, strategy, adopted_at, playbook_id FROM adopted_strategy WHERE user_id ="
                + " :user AND retired_at IS NULL ORDER BY symbol, style, regime DESC NULLS FIRST")
        .param("user", userId)
        .query((rs, row) -> map(rs))
        .list();
  }

  @Override
  public List<AdoptedStrategy> newestInForce(String symbol, TradingStyle style) {
    // Adopting retires everything else of that user, instrument and style, so the newest
    // adopter's rows in use are one strategy or the parts of one playbook.
    return jdbc.sql(
            "SELECT id, strategy, adopted_at, playbook_id FROM adopted_strategy WHERE symbol ="
                + " :symbol AND style = :style AND retired_at IS NULL AND user_id = (SELECT user_id"
                + " FROM adopted_strategy WHERE symbol = :symbol AND style = :style AND retired_at"
                + " IS NULL ORDER BY adopted_at DESC, id DESC LIMIT 1) ORDER BY regime DESC NULLS FIRST")
        .param("symbol", symbol)
        .param("style", style.name())
        .query((rs, row) -> map(rs))
        .list();
  }

  @Override
  public Optional<CandidateResult> justification(UUID userId, long id) {
    return jdbc.sql("SELECT strategy FROM adopted_strategy WHERE id = :id AND user_id = :user")
        .param("id", id)
        .param("user", userId)
        .query((rs, row) -> json.readValue(rs.getString("strategy"), CandidateResult.class))
        .optional();
  }

  @Override
  public List<UUID> usersWithActive() {
    return jdbc.sql("SELECT DISTINCT user_id FROM adopted_strategy WHERE retired_at IS NULL")
        .query((rs, row) -> rs.getObject("user_id", UUID.class))
        .list();
  }

  /** Reads one row; the stored search result holds the rules, the columns the playbook link. */
  private AdoptedStrategy map(ResultSet rs) throws SQLException {
    return AdoptionService.toAdopted(
        rs.getLong("id"),
        json.readValue(rs.getString("strategy"), CandidateResult.class),
        rs.getObject("adopted_at", OffsetDateTime.class).toInstant(),
        rs.getString("playbook_id"));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
