package ai.tradepilot.signal.decision;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * The adopted strategy a signal came from (ADR-0031), and the exit rules the trade manager uses for
 * it instead of its own: the strategy was tested with a fixed stop and target, an optional move of
 * the stop to the entry, and a time limit, so the live trade exits the same way.
 *
 * @param adoptedStrategyId the adoption
 * @param candidateId the strategy's id in its search, for example {@code BTCUSD-15m-EMA_CROSS-...}
 * @param breakEvenAtR profit in R that moves the stop to the entry; zero for never
 * @param timeStopBars candles after which an open trade is closed
 */
public record StrategyPlan(
    long adoptedStrategyId, String candidateId, BigDecimal breakEvenAtR, int timeStopBars) {

  /** Validates the exit rules. */
  public StrategyPlan {
    Objects.requireNonNull(candidateId, "candidateId");
    Objects.requireNonNull(breakEvenAtR, "breakEvenAtR");
    if (breakEvenAtR.signum() < 0) {
      throw new IllegalArgumentException("breakEvenAtR must not be negative");
    }
    if (timeStopBars < 1) {
      throw new IllegalArgumentException("timeStopBars must be at least 1");
    }
  }
}
