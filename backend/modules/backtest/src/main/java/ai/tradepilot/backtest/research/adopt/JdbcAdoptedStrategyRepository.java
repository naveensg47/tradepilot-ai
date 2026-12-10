package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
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
      UUID userId, long searchId, CandidateResult candidate, Instant adoptedAt) {
    long id =
        jdbc.sql(
                "INSERT INTO adopted_strategy (user_id, symbol, style, candidate_id, search_id,"
                    + " strategy, adopted_at) VALUES (:user, :symbol, :style, :candidate, :search,"
                    + " CAST(:strategy AS JSONB), :at) RETURNING id")
            .param("user", userId)
            .param("symbol", candidate.symbol())
            .param("style", candidate.style().name())
            .param("candidate", candidate.id())
            .param("search", searchId)
            .param("strategy", json.writeValueAsString(candidate))
            .param("at", utc(adoptedAt))
            .query(Long.class)
            .single();
    return AdoptionService.toAdopted(id, candidate, adoptedAt);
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
                "UPDATE adopted_strategy SET retired_at = :at WHERE id = :id AND user_id = :user"
                    + " AND retired_at IS NULL")
            .param("at", utc(at))
            .param("id", id)
            .param("user", userId)
            .update()
        == 1;
  }

  @Override
  public List<AdoptedStrategy> active(UUID userId) {
    return jdbc.sql(
            "SELECT id, strategy, adopted_at FROM adopted_strategy WHERE user_id = :user AND"
                + " retired_at IS NULL ORDER BY symbol, style")
        .param("user", userId)
        .query((rs, row) ->
            AdoptionService.toAdopted(
                rs.getLong("id"),
                json.readValue(rs.getString("strategy"), CandidateResult.class),
                rs.getObject("adopted_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  @Override
  public Optional<AdoptedStrategy> newestActive(String symbol, TradingStyle style) {
    return jdbc.sql(
            "SELECT id, strategy, adopted_at FROM adopted_strategy WHERE symbol = :symbol AND"
                + " style = :style AND retired_at IS NULL ORDER BY adopted_at DESC LIMIT 1")
        .param("symbol", symbol)
        .param("style", style.name())
        .query((rs, row) ->
            AdoptionService.toAdopted(
                rs.getLong("id"),
                json.readValue(rs.getString("strategy"), CandidateResult.class),
                rs.getObject("adopted_at", OffsetDateTime.class).toInstant()))
        .optional();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
