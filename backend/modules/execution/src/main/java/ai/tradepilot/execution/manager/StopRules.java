package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

/**
 * The trade manager's price arithmetic, kept pure so each rule can be tested on its own. Every
 * function works for both directions through the direction's sign: +1 for a long, -1 for a short.
 *
 * <p>Public because the backtest (ADR-0027) replays trades with exactly these rules.
 */
public final class StopRules {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  /** Not instantiable. */
  private StopRules() {}

  /**
   * Has the price reached a level in the trade's favour?
   *
   * @param direction long or short
   * @param price current price
   * @param level the level, for example target 1
   * @return {@code true} at or beyond the level
   */
  public static boolean reached(Direction direction, BigDecimal price, BigDecimal level) {
    return price.subtract(level).signum() * direction.sign() >= 0;
  }

  /**
   * The more favourable of two prices for the trade (higher for a long, lower for a short).
   *
   * @param direction long or short
   * @param a one price
   * @param b another price
   * @return the better one
   */
  public static BigDecimal better(Direction direction, BigDecimal a, BigDecimal b) {
    return a.subtract(b).signum() * direction.sign() >= 0 ? a : b;
  }

  /**
   * The break-even stop: the entry plus a small buffer for fees, on the profit side, rounded to the
   * tick away from the entry.
   *
   * @param direction long or short
   * @param entry average entry price
   * @param bufferPct buffer in percent of the entry
   * @param tick price increment
   * @return the stop price
   */
  public static BigDecimal breakEven(
      Direction direction, BigDecimal entry, BigDecimal bufferPct, BigDecimal tick) {
    return breakEven(direction, entry, bufferPct, BigDecimal.ZERO, tick);
  }

  /**
   * The break-even stop with a floor on the buffer (ADR-0113): the larger of {@code bufferPct} of
   * the entry and {@code minBuffer} points, so the buffer always pays the round-trip fees.
   *
   * @param direction long or short
   * @param entry average entry price
   * @param bufferPct buffer in percent of the entry
   * @param minBuffer smallest buffer in price points, for example the round-trip fees
   * @param tick price increment
   * @return the stop price
   */
  public static BigDecimal breakEven(
      Direction direction,
      BigDecimal entry,
      BigDecimal bufferPct,
      BigDecimal minBuffer,
      BigDecimal tick) {
    BigDecimal buffer = entry.multiply(bufferPct).divide(HUNDRED, 12, RoundingMode.HALF_UP);
    if (minBuffer != null && minBuffer.compareTo(buffer) > 0) {
      buffer = minBuffer;
    }
    BigDecimal raw = entry.add(buffer.multiply(BigDecimal.valueOf(direction.sign())));
    return toTick(
        raw, tick, direction == Direction.LONG ? RoundingMode.CEILING : RoundingMode.FLOOR);
  }

  /**
   * The trailing stop: a fixed number of ATRs behind the best price, rounded to the tick on the
   * loose side (so rounding never pulls it closer than intended).
   *
   * @param direction long or short
   * @param best most favourable price seen
   * @param atr average true range
   * @param multiple ATRs behind
   * @param tick price increment
   * @return the stop price
   */
  public static BigDecimal trailing(
      Direction direction, BigDecimal best, BigDecimal atr, BigDecimal multiple, BigDecimal tick) {
    BigDecimal raw =
        best.subtract(atr.multiply(multiple).multiply(BigDecimal.valueOf(direction.sign())));
    return toTick(
        raw, tick, direction == Direction.LONG ? RoundingMode.FLOOR : RoundingMode.CEILING);
  }

  /**
   * The swing stop (ADR-0073): just beyond the newest confirmed swing low for a long (swing high
   * for a short) in the candles given. A candle is a swing low when its low is below the lows of
   * the {@code strength} candles on each side (ties are not swings), so the newest {@code strength}
   * candles can never be one yet. A pivot whose neighbours are not back-to-back candles (a feed
   * gap) is not a swing. Rounded to the tick on the loose side.
   *
   * @param direction long or short
   * @param candles recent candles, oldest first
   * @param strength candles needed on each side
   * @param buffer distance beyond the swing, in price
   * @param tick price increment
   * @return the stop price, or {@code null} when no swing is confirmed yet
   */
  public static BigDecimal swingStop(
      Direction direction, List<Candle> candles, int strength, BigDecimal buffer, BigDecimal tick) {
    boolean isLong = direction == Direction.LONG;
    for (int i = candles.size() - 1 - strength; i >= strength; i--) {
      if (!contiguous(candles, i - strength, i + strength)) {
        continue;
      }
      BigDecimal pivot = isLong ? candles.get(i).low() : candles.get(i).high();
      boolean swing = true;
      for (int k = 1; k <= strength && swing; k++) {
        swing =
            beyondSide(isLong, pivot, candles.get(i - k))
                && beyondSide(isLong, pivot, candles.get(i + k));
      }
      if (swing) {
        BigDecimal raw = isLong ? pivot.subtract(buffer) : pivot.add(buffer);
        return toTick(raw, tick, isLong ? RoundingMode.FLOOR : RoundingMode.CEILING);
      }
    }
    return null;
  }

  /**
   * {@code true} when the candles from {@code from} to {@code to} follow each other with no candle
   * missing, so a swing is judged on the time span it claims (a feed gap would stretch it).
   */
  private static boolean contiguous(List<Candle> candles, int from, int to) {
    for (int j = from + 1; j <= to; j++) {
      Candle previous = candles.get(j - 1);
      Instant expected = previous.openTime().plus(previous.timeframe().duration());
      if (!candles.get(j).openTime().equals(expected)) {
        return false;
      }
    }
    return true;
  }

  /** {@code true} when the pivot is strictly below a neighbour's low (long) or above its high. */
  private static boolean beyondSide(boolean isLong, BigDecimal pivot, Candle neighbour) {
    return isLong ? pivot.compareTo(neighbour.low()) < 0 : pivot.compareTo(neighbour.high()) > 0;
  }

  /**
   * Is a new stop tighter than the current one, by at least one tick? Stops only ever move in the
   * trade's favour.
   *
   * @param direction long or short
   * @param current stop now
   * @param candidate proposed stop
   * @param tick price increment
   * @return {@code true} when the move tightens the stop
   */
  public static boolean tightens(
      Direction direction, BigDecimal current, BigDecimal candidate, BigDecimal tick) {
    return candidate
            .subtract(current)
            .multiply(BigDecimal.valueOf(direction.sign()))
            .compareTo(tick)
        >= 0;
  }

  /**
   * Is a stop far enough from the price that the exchange will not trigger it the moment it moves?
   *
   * @param direction long or short
   * @param price current price
   * @param stop proposed stop
   * @param minGap smallest distance allowed
   * @return {@code true} when the stop is on the losing side of the price by at least the gap
   */
  public static boolean safeDistance(
      Direction direction, BigDecimal price, BigDecimal stop, BigDecimal minGap) {
    return price.subtract(stop).multiply(BigDecimal.valueOf(direction.sign())).compareTo(minGap)
        >= 0;
  }

  /**
   * Rounds a price to a whole number of ticks.
   *
   * @param price the price
   * @param tick price increment
   * @param mode rounding direction
   * @return the rounded price
   */
  public static BigDecimal toTick(BigDecimal price, BigDecimal tick, RoundingMode mode) {
    if (tick == null || tick.signum() <= 0) {
      return price;
    }
    return price.divide(tick, 0, mode).multiply(tick).stripTrailingZeros();
  }
}
