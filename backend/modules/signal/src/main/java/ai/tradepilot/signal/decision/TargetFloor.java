package ai.tradepilot.signal.decision;

import java.math.BigDecimal;

/**
 * Port: the smallest first target (TP1) a trade on an instrument may have, so it always clears the
 * round-trip trading costs with something left over (ADR-0044). The AI's own-read settings
 * implement it from the configured costs; tests and backtests use {@link #NONE}.
 */
public interface TargetFloor {

  /** No floor. */
  TargetFloor NONE = symbol -> null;

  /**
   * The smallest first target.
   *
   * @param symbol instrument symbol
   * @return the distance from the entry in price points, or {@code null} for no floor
   */
  BigDecimal firstTargetFloor(String symbol);

  /**
   * The round-trip costs behind the floor, for messages.
   *
   * @param symbol instrument symbol
   * @return price points, or {@code null} when unknown
   */
  default BigDecimal costPoints(String symbol) {
    return null;
  }
}
