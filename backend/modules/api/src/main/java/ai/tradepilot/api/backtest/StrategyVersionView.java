package ai.tradepilot.api.backtest;

import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.backtest.strategy.StrategyVersion;
import java.time.Instant;

/**
 * A strategy version: one distinct set of rules.
 *
 * @param id version id
 * @param fingerprint short id of the rules
 * @param config the rules
 * @param createdAt first time they were used
 */
public record StrategyVersionView(
    long id, String fingerprint, StrategyConfig config, Instant createdAt) {

  /**
   * Builds the view.
   *
   * @param v a stored version
   * @return the view
   */
  public static StrategyVersionView from(StrategyVersion v) {
    return new StrategyVersionView(v.id(), v.fingerprint(), v.config(), v.createdAt());
  }
}
