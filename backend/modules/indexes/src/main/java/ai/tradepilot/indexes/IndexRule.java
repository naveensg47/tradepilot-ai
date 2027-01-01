package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * The rule itself, without any I/O (ADR-0195): a day that closes beyond the last five days' high or
 * low, on the side of its 50-day average, starts a trade that way at the next open.
 *
 * <p>It must stay the same as the rule tested on past prices, or its results cannot be compared.
 */
final class IndexRule {

  private static final int SCALE = 2;

  private final IndexSettings settings;

  /**
   * @param settings the rule's numbers
   */
  IndexRule(IndexSettings settings) {
    this.settings = settings;
  }

  /**
   * The closing prices that would start a trade.
   *
   * @param buyAbove a close above this is a buy
   * @param sellBelow a close below this is a sell
   */
  record StartPrices(BigDecimal buyAbove, BigDecimal sellBelow) {}

  /** The closing prices the day after these full days must go beyond; empty with too few days. */
  Optional<StartPrices> startPrices(List<DayBar> days) {
    if (days.size() < Math.max(settings.lookbackDays(), settings.trendDays())) {
      return Optional.empty();
    }
    List<DayBar> last = newest(days, settings.lookbackDays());
    List<DayBar> trend = newest(days, settings.trendDays());
    BigDecimal average =
        trend.stream()
            .map(DayBar::close)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .divide(BigDecimal.valueOf(trend.size()), SCALE, RoundingMode.HALF_UP);
    BigDecimal high = last.stream().map(DayBar::high).reduce(BigDecimal::max).orElseThrow();
    BigDecimal low = last.stream().map(DayBar::low).reduce(BigDecimal::min).orElseThrow();
    return Optional.of(new StartPrices(high.max(average), low.min(average)));
  }

  /** The side the newest full day calls for, or empty. */
  Optional<Side> signal(List<DayBar> days) {
    if (days.size() < settings.daysNeeded()) {
      return Optional.empty();
    }
    BigDecimal close = days.getLast().close();
    return startPrices(days.subList(0, days.size() - 1))
        .map(p ->
            close.compareTo(p.buyAbove()) > 0
                ? Side.BUY
                : close.compareTo(p.sellBelow()) < 0 ? Side.SELL : null);
  }

  /** Points between entry and stop: the usual day's move, gaps from the day before included. */
  BigDecimal stopPoints(List<DayBar> days) {
    BigDecimal sum = BigDecimal.ZERO;
    for (int i = days.size() - settings.rangeDays(); i < days.size(); i++) {
      BigDecimal before = days.get(i - 1).close();
      DayBar day = days.get(i);
      sum = sum.add(day.high().max(before)).subtract(day.low().min(before));
    }
    return sum.multiply(settings.stopRanges())
        .divide(BigDecimal.valueOf(settings.rangeDays()), SCALE, RoundingMode.HALF_UP);
  }

  /** The newest days of a list. */
  private static List<DayBar> newest(List<DayBar> days, int count) {
    return days.subList(days.size() - count, days.size());
  }
}
