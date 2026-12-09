package ai.tradepilot.backtest.strategy;

import java.util.List;
import java.util.Optional;

/** Stores strategy versions, one per distinct set of rules (ADR-0027). */
public interface StrategyVersionRepository {

  /**
   * Returns the version of these rules, creating it the first time they are seen.
   *
   * @param config the rules
   * @return the stored version
   */
  StrategyVersion findOrCreate(StrategyConfig config);

  /**
   * One version.
   *
   * @param id version id
   * @return the version, or empty
   */
  Optional<StrategyVersion> find(long id);

  /**
   * All versions, newest first.
   *
   * @return versions
   */
  List<StrategyVersion> all();
}
