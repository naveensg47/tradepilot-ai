package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Shared test data: the shipped numbers of the rule and simple price histories. */
final class Fixtures {

  static final IndexSettings.Market NIFTY =
      new IndexSettings.Market("NIFTY50", "Nifty 50", "^NSEI", 65);

  /** Friday 1 January 2027. */
  static final LocalDate FRIDAY = LocalDate.of(2027, 1, 1);

  private Fixtures() {}

  /** The shipped rule with one market and one holiday, Tuesday 26 January. */
  static IndexSettings settings() {
    return new IndexSettings(
        true,
        "https://feed.test/{symbol}",
        List.of(NIFTY),
        5,
        50,
        14,
        BigDecimal.ONE,
        new BigDecimal("2"),
        new BigDecimal("0.08"),
        new BigDecimal("5"),
        Set.of(LocalDate.of(2027, 1, 26)));
  }

  /** One day of prices. */
  static DayBar bar(LocalDate day, String open, String high, String low, String close) {
    return new DayBar(
        day,
        new BigDecimal(open),
        new BigDecimal(high),
        new BigDecimal(low),
        new BigDecimal(close));
  }

  /** Sixty quiet weekdays between 24,900 and 25,100 that end the day before the given one. */
  static List<DayBar> quietBefore(LocalDate day) {
    TradingDays calendar = new TradingDays(Set.of());
    List<DayBar> days = new ArrayList<>();
    for (LocalDate d = day.minusDays(1); days.size() < 60; d = d.minusDays(1)) {
      if (calendar.isTradingDay(d)) {
        days.addFirst(bar(d, "25000", "25100", "24900", "25000"));
      }
    }
    return days;
  }
}
