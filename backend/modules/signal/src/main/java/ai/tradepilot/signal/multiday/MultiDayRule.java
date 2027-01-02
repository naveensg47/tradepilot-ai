package ai.tradepilot.signal.multiday;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The multi-day rule itself, without any I/O (ADR-0130, ADR-0145): join an hourly close beyond the
 * last days' high or low when it goes with the longer trend, with a stop one day range away and a
 * target at twice that distance.
 *
 * <p>It must stay the same as the rule tested on past prices, or its results cannot be compared.
 */
final class MultiDayRule {

  /** Decimals kept in the average day range. */
  private static final int RANGE_SCALE = 4;

  /** A missed move is joined at most this share of the stop distance away from its breakout. */
  private static final BigDecimal JOIN_WITHIN = new BigDecimal("0.5");

  private MultiDayRule() {}

  /**
   * The prices that would start a trade. The trend is part of them: a buy must also close above the
   * average price of the trend days and a sell below it.
   *
   * @param high the higher of the last days' high and the average price; a close above it buys
   * @param low the lower of the last days' low and the average price; a close below it sells
   */
  record Range(BigDecimal high, BigDecimal low) {}

  /**
   * The start prices after these candles.
   *
   * @param candles 1 hour candles, oldest first
   * @param settings the rule's numbers
   * @return the range, or empty with too few candles
   */
  static Optional<Range> range(List<Candle> candles, MultiDaySettings settings) {
    int size = candles.size();
    if (size < settings.candlesForRange()) {
      return Optional.empty();
    }
    List<Candle> last = candles.subList(size - settings.lookbackHours(), size);
    BigDecimal average =
        averageClose(candles.subList(size - settings.trendDays() * MultiDaySettings.DAY, size));
    return Optional.of(new Range(highest(last).max(average), lowest(last).min(average)));
  }

  /**
   * Which way the newest candle breaks out: it must close beyond the start prices of the candles
   * before it. Touching the edge is not enough.
   *
   * @param candles 1 hour candles, oldest first; the last one just closed
   * @param settings the rule's numbers
   * @return the direction to trade, or empty when there is no breakout or too little history
   */
  static Optional<Direction> breakout(List<Candle> candles, MultiDaySettings settings) {
    if (candles.size() < settings.candlesNeeded()) {
      return Optional.empty();
    }
    BigDecimal close = candles.getLast().close();
    return range(candles.subList(0, candles.size() - 1), settings)
        .map(r ->
            close.compareTo(r.high()) > 0
                ? Direction.LONG
                : close.compareTo(r.low()) < 0 ? Direction.SHORT : null);
  }

  /**
   * The newest breakout of the last hours that started no trade and whose move can still be joined
   * (ADR-0208): its own stop and target were not touched since, and the newest close is at most
   * half a stop away from its price, on either side.
   *
   * @param candles 1 hour candles, oldest first; the last one just closed without a breakout
   * @param settings the rule's numbers
   * @param handled when the rule last sent or ended a trade; a breakout up to then is done with. Or
   *     {@code null} when it never did
   * @return the direction to join, or empty when there is nothing to join
   */
  static Optional<Direction> missed(
      List<Candle> candles, MultiDaySettings settings, Instant handled) {
    Candle newest = candles.getLast();
    Instant oldest = newest.openTime().minus(Duration.ofHours(settings.joinHours()));
    for (int i = candles.size() - 2; i >= 0; i--) {
      Candle candle = candles.get(i);
      if (candle.openTime().isBefore(oldest)
          || (handled != null && handled.isAfter(candle.openTime()))) {
        return Optional.empty();
      }
      List<Candle> known = candles.subList(0, i + 1);
      Optional<Direction> direction = breakout(known, settings);
      if (direction.isPresent()) {
        // Only the newest one counts: an older move was already followed by this one.
        List<Candle> since = candles.subList(i + 1, candles.size());
        return direction.filter(d ->
            stillRunning(
                d,
                candle.close(),
                dayRange(known, settings).multiply(settings.stopRanges()),
                since,
                settings));
      }
    }
    return Optional.empty();
  }

  /** Whether a trade of the missed breakout would still be open, with the price near its entry. */
  private static boolean stillRunning(
      Direction direction,
      BigDecimal entry,
      BigDecimal risk,
      List<Candle> since,
      MultiDaySettings settings) {
    BigDecimal reward = risk.multiply(settings.targetShare());
    BigDecimal up = highest(since).subtract(entry);
    BigDecimal down = entry.subtract(lowest(since));
    boolean buy = direction == Direction.LONG;
    boolean ended =
        (buy ? down : up).compareTo(risk) >= 0 || (buy ? up : down).compareTo(reward) >= 0;
    BigDecimal away = since.getLast().close().subtract(entry).abs();
    return !ended && away.compareTo(risk.multiply(JOIN_WITHIN)) <= 0;
  }

  /**
   * How far the price usually travels in a day: high minus low of every 24 hour window ending in
   * the last {@code rangeDays} days, averaged.
   *
   * @param candles at least {@link MultiDaySettings#candlesNeeded()} 1 hour candles, oldest first
   * @param settings the rule's numbers
   * @return the average day range in points
   */
  static BigDecimal dayRange(List<Candle> candles, MultiDaySettings settings) {
    int windows = settings.rangeDays() * MultiDaySettings.DAY;
    BigDecimal sum = BigDecimal.ZERO;
    for (int end = candles.size() - windows; end < candles.size(); end++) {
      List<Candle> day = candles.subList(end - MultiDaySettings.DAY + 1, end + 1);
      sum = sum.add(highest(day)).subtract(lowest(day));
    }
    return sum.divide(BigDecimal.valueOf(windows), RANGE_SCALE, RoundingMode.HALF_UP);
  }

  /**
   * Entry, stop and target of a trade. The rule has one target, so all three are the same.
   *
   * @param direction the way it broke out
   * @param entry the breakout candle's close
   * @param dayRange the average day range
   * @param tick the instrument's tick size
   * @param settings the rule's numbers
   * @return the levels, rounded to the tick
   */
  static TradeLevels levels(
      Direction direction,
      BigDecimal entry,
      BigDecimal dayRange,
      BigDecimal tick,
      MultiDaySettings settings) {
    BigDecimal sign = BigDecimal.valueOf(direction.sign());
    BigDecimal risk = toTick(dayRange.multiply(settings.stopRanges()), tick);
    BigDecimal reward = toTick(risk.multiply(settings.targetShare()), tick);
    BigDecimal target = entry.add(reward.multiply(sign));
    return new TradeLevels(
        entry,
        entry.subtract(risk.multiply(sign)),
        target,
        target,
        target,
        risk,
        reward.divide(risk, 2, RoundingMode.HALF_UP),
        null);
  }

  /** Rounds a distance to whole ticks. */
  private static BigDecimal toTick(BigDecimal value, BigDecimal tick) {
    return value.divide(tick, 0, RoundingMode.HALF_UP).multiply(tick);
  }

  /** Average close of the candles. */
  private static BigDecimal averageClose(List<Candle> candles) {
    BigDecimal sum = candles.stream().map(Candle::close).reduce(BigDecimal.ZERO, BigDecimal::add);
    return sum.divide(BigDecimal.valueOf(candles.size()), RANGE_SCALE, RoundingMode.HALF_UP);
  }

  /** Highest high of the candles. */
  private static BigDecimal highest(List<Candle> candles) {
    return candles.stream().map(Candle::high).reduce(BigDecimal::max).orElseThrow();
  }

  /** Lowest low of the candles. */
  private static BigDecimal lowest(List<Candle> candles) {
    return candles.stream().map(Candle::low).reduce(BigDecimal::min).orElseThrow();
  }
}
