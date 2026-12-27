package ai.tradepilot.signal.rangetrial;

import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * The sideways rule itself, without any I/O (ADR-0146), on 15 minute candles:
 *
 * <ol>
 *   <li>The range is the highest high and lowest low of the 4 days before the newest candle.
 *   <li>The market counts as sideways when the ADX of the candle before is below 15.
 *   <li>Buy when the newest candle closes below the lower Bollinger band, in the lower half of the
 *       range; sell when it closes above the upper band, in the upper half.
 *   <li>The stop sits a quarter of the range beyond its edge, the target at 80% of the way across.
 * </ol>
 *
 * <p>It must stay the same as the rule tested on past prices, or its results cannot be compared.
 */
final class RangeTrialRule {

  /** 15 minute candles in the range: 4 days. */
  static final int RANGE_CANDLES = 4 * 96;

  /** Candles loaded per check, so the ADX and the averages have settled. */
  static final int CANDLES = 500;

  /** Below this ADX there is no trend to speak of. */
  private static final double SIDEWAYS_ADX = 15;

  private static final BigDecimal HALF = new BigDecimal("0.5");
  private static final BigDecimal STOP_BEYOND = new BigDecimal("0.25");
  private static final BigDecimal TARGET_ACROSS = new BigDecimal("0.8");

  private RangeTrialRule() {}

  /**
   * What the newest candle says.
   *
   * @param sideways whether the market counts as sideways
   * @param plan the trade to start, or {@code null}
   */
  record Reading(boolean sideways, Plan plan) {}

  /**
   * A trade the rule wants.
   *
   * @param direction buy or sell
   * @param stop where it is wrong
   * @param target where it takes its profit
   */
  record Plan(Direction direction, BigDecimal stop, BigDecimal target) {}

  /**
   * Reads the newest candle.
   *
   * @param series indicators of at least {@link #RANGE_CANDLES} + 1 candles, the last one just
   *     closed
   * @return the reading
   */
  static Reading read(IndicatorSeries series) {
    int last = series.lastIndex();
    if (last < RANGE_CANDLES) {
      throw new IllegalArgumentException("Needs more than " + RANGE_CANDLES + " candles");
    }
    if (!(series.snapshotAt(last - 1).adx14() < SIDEWAYS_ADX)) {
      return new Reading(false, null);
    }
    List<Candle> range = series.candles().subList(last - RANGE_CANDLES, last);
    BigDecimal high = range.stream().map(Candle::high).reduce(BigDecimal::max).orElseThrow();
    BigDecimal low = range.stream().map(Candle::low).reduce(BigDecimal::min).orElseThrow();
    BigDecimal close = series.candles().get(last).close();
    if (close.compareTo(low) <= 0 || close.compareTo(high) >= 0) {
      return new Reading(true, null); // It has left the range; that is a breakout, not a turn.
    }
    BigDecimal height = high.subtract(low);
    BigDecimal middle = low.add(height.multiply(HALF));
    IndicatorSnapshot now = series.snapshotAt(last);
    BigDecimal beyond = height.multiply(STOP_BEYOND);
    BigDecimal across = height.multiply(TARGET_ACROSS);
    if (now.bbPercentB() < 0 && close.compareTo(middle) < 0) {
      return new Reading(true, new Plan(Direction.LONG, low.subtract(beyond), low.add(across)));
    }
    if (now.bbPercentB() > 1 && close.compareTo(middle) > 0) {
      return new Reading(true, new Plan(Direction.SHORT, high.add(beyond), high.subtract(across)));
    }
    return new Reading(true, null);
  }

  /**
   * Entry, stop and target of a trade. The rule has one target, so all three are the same.
   *
   * @param plan what the rule wants
   * @param entry the newest candle's close
   * @param tick the instrument's tick size
   * @return the levels, rounded to the tick
   */
  static Optional<TradeLevels> levels(Plan plan, BigDecimal entry, BigDecimal tick) {
    BigDecimal stop = toTick(plan.stop(), tick);
    BigDecimal target = toTick(plan.target(), tick);
    BigDecimal risk = entry.subtract(stop).abs();
    BigDecimal reward = target.subtract(entry).abs();
    if (risk.signum() == 0 || reward.signum() == 0) {
      return Optional.empty(); // A range of a few ticks: nothing to trade.
    }
    return Optional.of(
        new TradeLevels(
            entry,
            stop,
            target,
            target,
            target,
            risk,
            reward.divide(risk, 2, RoundingMode.HALF_UP),
            null));
  }

  /** Rounds a price to whole ticks. */
  private static BigDecimal toTick(BigDecimal value, BigDecimal tick) {
    return value.divide(tick, 0, RoundingMode.HALF_UP).multiply(tick);
  }
}
