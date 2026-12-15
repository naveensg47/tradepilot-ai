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
   * @param candidate the strategy with its results; a playbook part carries its market kind
   * @param playbookId the playbook it is a part of, or {@code null} for a single strategy
   * @param adoptedAt when
   * @return the adoption
   */
  AdoptedStrategy save(
      UUID userId, long searchId, CandidateResult candidate, String playbookId, Instant adoptedAt);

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
   * Retires one adoption; for a playbook part, the whole playbook (ADR-0032).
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
   * What the newest adopter of one instrument and style uses: one strategy, or every part of one
   * playbook (ADR-0032).
   *
   * @param symbol instrument
   * @param style trading style
   * @return the adoptions, empty when none is in use
   */
  List<AdoptedStrategy> newestInForce(String symbol, TradingStyle style);

  /**
   * The search result an adoption was made from: its rules and the results that justified it
   * (ADR-0067 compares fresh results with them).
   *
   * @param userId owner
   * @param id adoption id
   * @return the stored result, empty when there is no such adoption
   */
  Optional<CandidateResult> justification(UUID userId, long id);

  /**
   * Accounts with at least one adoption in use, for the daily health check (ADR-0067).
   *
   * @return account ids
   */
  List<UUID> usersWithActive();
}
