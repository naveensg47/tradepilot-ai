package ai.tradepilot.common.strategy;

import ai.tradepilot.common.domain.TradingStyle;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read port for the strategies a trader adopted from a strategy search (Phase 3c, ADR-0030). It
 * lives in {@code common} so the live signal pipeline can read adoptions without depending on the
 * backtest module.
 */
public interface AdoptedStrategies {

  /**
   * The strategy in use for one instrument and style.
   *
   * @param userId account owner
   * @param symbol instrument
   * @param style trading style
   * @return the adopted strategy, or empty when the style's defaults apply
   */
  Optional<AdoptedStrategy> active(UUID userId, String symbol, TradingStyle style);

  /**
   * Every strategy in use for an account.
   *
   * @param userId account owner
   * @return adoptions: per instrument and style one strategy, or the parts of one playbook
   */
  List<AdoptedStrategy> active(UUID userId);

  /**
   * The strategy the live signal pipeline uses for one instrument and style (ADR-0031). Signals are
   * made once per instrument, not per account, and until per-user keys arrive (Phase 4) one trader
   * owns the app, so this is the newest adoption in use by anyone: one strategy, or every part of
   * one regime playbook (ADR-0032).
   *
   * @param symbol instrument
   * @param style trading style
   * @return the strategy or playbook in force, or empty when the style's own rules apply
   */
  Optional<StrategyInForce> forSignals(String symbol, TradingStyle style);

  /**
   * Whether an adoption is still on trial (ADR-0148): its signals are stored, but it may not place
   * orders yet.
   *
   * @param adoptedStrategyId the adoption
   * @return {@code true} while it only practises
   */
  default boolean onTrial(long adoptedStrategyId) {
    return false;
  }

  /**
   * A port with nothing adopted, for tests and for apps without the research module.
   *
   * @return an empty port
   */
  static AdoptedStrategies none() {
    return new AdoptedStrategies() {
      @Override
      public Optional<AdoptedStrategy> active(UUID userId, String symbol, TradingStyle style) {
        return Optional.empty();
      }

      @Override
      public List<AdoptedStrategy> active(UUID userId) {
        return List.of();
      }

      @Override
      public Optional<StrategyInForce> forSignals(String symbol, TradingStyle style) {
        return Optional.empty();
      }
    };
  }
}
