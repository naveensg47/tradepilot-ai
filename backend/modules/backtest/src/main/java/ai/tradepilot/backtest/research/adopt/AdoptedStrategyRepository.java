package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of adopted strategies. */
public interface AdoptedStrategyRepository {

  /**
   * Stores a new adoption, in use from now.
   *
   * @param userId owner
   * @param searchId search it came from
   * @param candidate the strategy with its results
   * @param adoptedAt when
   * @return the adoption
   */
  AdoptedStrategy save(UUID userId, long searchId, CandidateResult candidate, Instant adoptedAt);

  /**
   * Retires the strategy in use for one instrument and style, if any.
   *
   * @param userId owner
   * @param symbol instrument
   * @param style trading style
   * @param at when
   * @return rows changed
   */
  int retireActive(UUID userId, String symbol, TradingStyle style, Instant at);

  /**
   * Retires one adoption.
   *
   * @param userId owner
   * @param id adoption id
   * @param at when
   * @return {@code true} if it was in use
   */
  boolean retire(UUID userId, long id, Instant at);

  /**
   * Every adoption in use.
   *
   * @param userId owner
   * @return adoptions
   */
  List<AdoptedStrategy> active(UUID userId);

  /**
   * The newest adoption in use for one instrument and style, by any account.
   *
   * @param symbol instrument
   * @param style trading style
   * @return the adoption, or empty
   */
  Optional<AdoptedStrategy> newestActive(String symbol, TradingStyle style);
}
