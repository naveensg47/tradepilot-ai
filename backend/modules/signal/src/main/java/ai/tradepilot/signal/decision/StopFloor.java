package ai.tradepilot.signal.decision;

import java.math.BigDecimal;

/**
 * Port: the closest stop a trade may have (ADR-0118), so that neither a normal pullback nor the
 * trading costs take it out before the idea is wrong. Tests and backtests use {@link #NONE}.
 */
@FunctionalInterface
public interface StopFloor {

  /** No floor. */
  StopFloor NONE = (symbol, entry) -> BigDecimal.ZERO;

  /**
   * The closest stop allowed now.
   *
   * @param symbol instrument symbol
   * @param entry entry price
   * @return the distance from the entry in price points, zero for no floor
   */
  BigDecimal minStopPoints(String symbol, BigDecimal entry);
}
