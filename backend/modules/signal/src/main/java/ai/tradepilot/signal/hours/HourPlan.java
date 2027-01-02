package ai.tradepilot.signal.hours;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * What a rule sees at its hour, and how its trade would have ended on real prices (ADR-0209). No
 * side effects, so the live trade and the practice results come from the same numbers. Prices are
 * {@code double}: nothing here becomes an order price without {@link HourTrader} rounding it.
 *
 * @param movePct the move it looked at, percent of the price
 * @param direction which way to trade, or {@code null} when the move was too small
 * @param stopPct stop distance, percent of the entry price
 * @param targetPct target distance, percent of the entry price; 0 = none
 */
record HourPlan(double movePct, Direction direction, double stopPct, double targetPct) {

  /** The candle size prices are read from. */
  static final Timeframe FRAME = Timeframe.M5;

  /** Full days (UTC) that make up the usual day range. */
  static final int RANGE_DAYS = 14;

  private static final double MINUTES_PER_DAY = 1440;

  /**
   * What the rule says.
   *
   * @param rule the rule
   * @param before the close {@link HourRule#lookBackMinutes()} earlier
   * @param now the close at the rule's hour
   * @param usualRangePct the usual day range in percent; only read by rules that measure by it
   * @return the plan
   */
  static HourPlan of(HourRule rule, double before, double now, double usualRangePct) {
    HourRule.Limits limits = rule.limits();
    double move = (now / before - 1) * 100;
    double scale = limits.byUsualRange() ? usualRangePct : 1;
    double smallest =
        limits.byUsualRange()
            ? limits.minMove() * scale * Math.sqrt(rule.lookBackMinutes() / MINUTES_PER_DAY)
            : limits.minMove();
    Direction direction = null;
    if (Math.abs(move) > smallest) {
      direction = (move > 0) == rule.withMove() ? Direction.LONG : Direction.SHORT;
    }
    return new HourPlan(move, direction, limits.stop() * scale, limits.target());
  }

  /**
   * The result of the trade after costs, had it been taken at the first candle's open.
   *
   * @param rule the rule, for its costs
   * @param held candles from the rule's hour to its last one, oldest first
   * @return the result in percent of the entry price
   */
  double result(HourRule rule, List<Candle> held) {
    double entry = held.getFirst().open().doubleValue();
    int sign = direction.sign();
    double stop = entry * (1 - sign * stopPct / 100);
    double gross = Double.NaN;
    for (Candle c : held) {
      boolean stopped = sign > 0 ? c.low().doubleValue() <= stop : c.high().doubleValue() >= stop;
      if (stopped) {
        // A gap beyond the stop fills at the worse price.
        double open = c.open().doubleValue();
        double fill = sign > 0 ? Math.min(stop, open) : Math.max(stop, open);
        gross = percent(entry, fill, sign) - rule.costs().stopSlip();
        break;
      }
      double best = sign > 0 ? c.high().doubleValue() : c.low().doubleValue();
      if (targetPct > 0 && percent(entry, best, sign) >= targetPct) {
        gross = targetPct;
        break;
      }
    }
    if (Double.isNaN(gross)) {
      gross = percent(entry, held.getLast().close().doubleValue(), sign);
    }
    return gross - rule.costs().roundTrip();
  }

  /**
   * The average day range of the last {@link #RANGE_DAYS} full UTC days.
   *
   * @param hours 1 hour candles of exactly those days, oldest first
   * @param firstDay start of the first of them
   * @return percent of the price, or empty when a day has no candles
   */
  static Optional<Double> usualRange(List<Candle> hours, Instant firstDay) {
    double sum = 0;
    for (int day = 0; day < RANGE_DAYS; day++) {
      Instant from = firstDay.plus(Duration.ofDays(day));
      Instant to = from.plus(Duration.ofDays(1));
      List<Candle> own =
          hours.stream()
              .filter(c -> !c.openTime().isBefore(from) && c.openTime().isBefore(to))
              .toList();
      if (own.isEmpty()) {
        return Optional.empty();
      }
      double high = own.stream().mapToDouble(c -> c.high().doubleValue()).max().orElseThrow();
      double low = own.stream().mapToDouble(c -> c.low().doubleValue()).min().orElseThrow();
      sum += (high - low) / own.getLast().close().doubleValue() * 100;
    }
    return Optional.of(sum / RANGE_DAYS);
  }

  /** The gain from one price to another in percent, for a buy (1) or a sell (-1). */
  private static double percent(double from, double to, int sign) {
    return sign * (to / from - 1) * 100;
  }
}
