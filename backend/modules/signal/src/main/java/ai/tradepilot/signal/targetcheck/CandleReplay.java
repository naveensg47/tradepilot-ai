package ai.tradepilot.signal.targetcheck;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Walks candles forward from a setup and decides which price came first. Pure function, no I/O.
 *
 * <p>Candles only give high and low, not the order inside the candle, so when one candle touches
 * both the stop and a target the replay counts the stop: the check errs on the side of caution, the
 * same pessimistic rule as the signal tracker (ADR-0019).
 */
final class CandleReplay {

  private CandleReplay() {}

  /**
   * Replays one setup.
   *
   * @param direction long or short
   * @param entry entry price
   * @param stop stop-loss price
   * @param t1 the code's first target (1R)
   * @param points the trader's target in price points
   * @param signalTime when the setup was known (its candle's close)
   * @param entryDeadline for a limit entry, the time by which the entry price must be touched;
   *     {@code null} when the entry is filled at {@code signalTime} (market at the close)
   * @param end end of the holding time
   * @param candles replay candles, oldest first, all opening at or after {@code signalTime}
   * @return how the setup ended
   */
  static ReplayResult replay(
      Direction direction,
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal t1,
      BigDecimal points,
      Instant signalTime,
      Instant entryDeadline,
      Instant end,
      List<Candle> candles) {
    int sign = direction.sign();
    BigDecimal target = entry.add(points.multiply(BigDecimal.valueOf(sign)));
    BigDecimal stopPoints = entry.subtract(stop).abs();
    BigDecimal t1Points = t1.subtract(entry).abs();
    boolean filled = entryDeadline == null;
    TargetOutcome outcome = null;
    BigDecimal result = BigDecimal.ZERO;
    Duration timeToTarget = null;
    Boolean t1First = null;
    BigDecimal lastClose = entry;

    for (Candle c : candles) {
      if (!c.openTime().isBefore(end)) {
        break;
      }
      if (!filled) {
        if (!c.openTime().isBefore(entryDeadline)) {
          return new ReplayResult(
              TargetOutcome.NOT_FILLED, BigDecimal.ZERO, null, false, stopPoints, t1Points);
        }
        if (c.low().compareTo(entry) > 0 || c.high().compareTo(entry) < 0) {
          continue;
        }
        filled = true;
      }
      boolean stopHit = sign > 0 ? c.low().compareTo(stop) <= 0 : c.high().compareTo(stop) >= 0;
      boolean targetHit =
          sign > 0 ? c.high().compareTo(target) >= 0 : c.low().compareTo(target) <= 0;
      boolean t1Hit = sign > 0 ? c.high().compareTo(t1) >= 0 : c.low().compareTo(t1) <= 0;
      if (t1First == null && (stopHit || t1Hit)) {
        t1First = !stopHit;
      }
      if (outcome == null && stopHit) {
        outcome = TargetOutcome.STOP;
        result = stopPoints.negate();
      } else if (outcome == null && targetHit) {
        outcome = TargetOutcome.TARGET;
        result = points;
        timeToTarget = Duration.between(signalTime, c.openTime().plus(duration(c)));
      }
      lastClose = c.close();
      if (outcome != null && t1First != null) {
        break;
      }
    }
    if (!filled) {
      return new ReplayResult(
          TargetOutcome.NOT_FILLED, BigDecimal.ZERO, null, false, stopPoints, t1Points);
    }
    if (outcome == null) {
      outcome = TargetOutcome.TIMED_OUT;
      result = lastClose.subtract(entry).multiply(BigDecimal.valueOf(sign));
    }
    return new ReplayResult(
        outcome, result, timeToTarget, Boolean.TRUE.equals(t1First), stopPoints, t1Points);
  }

  /** Length of one replay candle. */
  private static Duration duration(Candle c) {
    return c.timeframe().duration();
  }
}
