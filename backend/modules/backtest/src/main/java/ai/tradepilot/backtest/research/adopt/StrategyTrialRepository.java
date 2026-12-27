package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.common.strategy.AdoptedStrategy;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Storage of strategy trials (Repository pattern, ADR-0148). */
public interface StrategyTrialRepository {

  /**
   * Whether the same strategy was in use before, in the same place, and allowed to trade then.
   *
   * @param userId owner
   * @param strategy the strategy adopted now
   * @return {@code true} when it is not new
   */
  boolean tradedBefore(UUID userId, AdoptedStrategy strategy);

  /**
   * Starts a trial.
   *
   * @param adoptedStrategyId the adoption
   * @param startedAt now
   * @param endsAt when it may start trading at the earliest
   */
  void start(long adoptedStrategyId, Instant startedAt, Instant endsAt);

  /**
   * The running trials of the strategies an account has in use.
   *
   * @param userId owner
   * @return running trials
   */
  List<StrategyTrial> running(UUID userId);

  /**
   * Whether one adoption is on trial now.
   *
   * @param adoptedStrategyId the adoption
   * @return {@code true} while it may not place orders
   */
  boolean onTrial(long adoptedStrategyId);

  /**
   * Stores the newest practice result of a running trial.
   *
   * @param adoptedStrategyId the adoption
   * @param practice its practice trades
   * @param at when they were checked
   */
  void record(long adoptedStrategyId, StrategyTrial.Practice practice, Instant at);

  /**
   * Ends running trials together, so the parts of a playbook start as one.
   *
   * @param adoptedStrategyIds the adoptions
   * @param outcome how they ended
   * @param at now
   * @return trials ended; 0 when none was running
   */
  int finish(Collection<Long> adoptedStrategyIds, StrategyTrial.Outcome outcome, Instant at);
}
