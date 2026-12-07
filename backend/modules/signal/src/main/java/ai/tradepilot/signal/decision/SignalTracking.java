package ai.tradepilot.signal.decision;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * How a signal's paper trade has played out so far, as stored on the {@code signal} row (Flyway
 * V6). Every R value is a multiple of the plan's risk per unit: -1 means the full stop distance was
 * lost, +3 means target 3 was reached.
 *
 * @param status current state
 * @param bestTarget highest target reached while active (0 to 3)
 * @param activatedAt when the price reached the entry; null while NEW or EXPIRED
 * @param closedAt when the paper trade ended; null while open
 * @param exitPrice price the paper trade ended at; null while open
 * @param resultR result in R; null while open, 0 when expired
 * @param maxFavourableR furthest move in the trade's favour while active, in R; null before entry
 * @param maxAdverseR furthest move against the trade while active, in R (zero or negative)
 */
public record SignalTracking(
    SignalStatus status,
    int bestTarget,
    Instant activatedAt,
    Instant closedAt,
    BigDecimal exitPrice,
    BigDecimal resultR,
    BigDecimal maxFavourableR,
    BigDecimal maxAdverseR) {

  /**
   * @return the tracking state of a freshly created signal
   */
  public static SignalTracking created() {
    return new SignalTracking(SignalStatus.NEW, 0, null, null, null, null, null, null);
  }
}
