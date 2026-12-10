package ai.tradepilot.common.strategy;

import ai.tradepilot.common.domain.TradingStyle;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read port for the strategies a trader adopted from a strategy search (Phase 3c, ADR-0029). It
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
   * @return adoptions, one per instrument and style at most
   */
  List<AdoptedStrategy> active(UUID userId);
}
