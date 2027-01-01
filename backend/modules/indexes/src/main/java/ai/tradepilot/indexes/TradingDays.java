package ai.tradepilot.indexes;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;

/**
 * When the Indian stock exchanges trade: weekdays 9:15 to 15:30 India time, except holidays. A day
 * counts as over a little later, when the feed has its final price.
 */
final class TradingDays {

  /** India has one time zone and no daylight saving. */
  static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

  /** Start of trading. */
  static final LocalTime OPEN = LocalTime.of(9, 15);

  /** End of trading. */
  static final LocalTime CLOSE = LocalTime.of(15, 30);

  private static final LocalTime SETTLED = LocalTime.of(9, 30);
  private static final LocalTime FINAL = LocalTime.of(15, 45);

  private final Set<LocalDate> holidays;

  /**
   * @param holidays weekdays without trading
   */
  TradingDays(Set<LocalDate> holidays) {
    this.holidays = holidays;
  }

  /** Whether the exchanges trade on a day. */
  boolean isTradingDay(LocalDate day) {
    return day.getDayOfWeek() != DayOfWeek.SATURDAY
        && day.getDayOfWeek() != DayOfWeek.SUNDAY
        && !holidays.contains(day);
  }

  /** Whether a day has traded long enough for the feed's opening price to be settled. */
  boolean hasOpened(LocalDate day, Instant now) {
    return !now.isBefore(day.atTime(SETTLED).atZone(INDIA).toInstant());
  }

  /** Whether a day's trading is over and its prices are final. */
  boolean isOver(LocalDate day, Instant now) {
    return !now.isBefore(day.atTime(FINAL).atZone(INDIA).toInstant());
  }

  /** The moment trading starts on the first trading day after a day. */
  Instant nextOpen(LocalDate day) {
    LocalDate next = day.plusDays(1);
    while (!isTradingDay(next)) {
      next = next.plusDays(1);
    }
    return next.atTime(OPEN).atZone(INDIA).toInstant();
  }

  /** The newest trading day that is over. */
  LocalDate lastOver(Instant now) {
    LocalDate day = now.atZone(INDIA).toLocalDate();
    while (!isTradingDay(day) || !isOver(day, now)) {
      day = day.minusDays(1);
    }
    return day;
  }

  /** The newest trading day before a day. */
  LocalDate before(LocalDate day) {
    LocalDate found = day.minusDays(1);
    while (!isTradingDay(found)) {
      found = found.minusDays(1);
    }
    return found;
  }

  /** Trading days after one day, up to and including another. */
  int between(LocalDate day, LocalDate until) {
    return (int) day.plusDays(1).datesUntil(until.plusDays(1)).filter(this::isTradingDay).count();
  }

  /** Whether the exchanges trade at a moment. */
  boolean isOpen(Instant now) {
    LocalTime time = now.atZone(INDIA).toLocalTime();
    return isTradingDay(now.atZone(INDIA).toLocalDate())
        && !time.isBefore(OPEN)
        && time.isBefore(CLOSE);
  }

  /**
   * The next expiry of weekly options that is at least some trading days away. When the weekday is
   * a holiday, they expire on the trading day before it.
   *
   * @param day start
   * @param weekday expiry weekday
   * @param atLeast trading days that must be left after the start
   * @return the expiry day
   */
  LocalDate expiry(LocalDate day, DayOfWeek weekday, int atLeast) {
    LocalDate week = day.with(TemporalAdjusters.nextOrSame(weekday));
    while (true) {
      LocalDate expiry = isTradingDay(week) ? week : before(week);
      if (!expiry.isBefore(day) && between(day, expiry) >= atLeast) {
        return expiry;
      }
      week = week.plusWeeks(1);
    }
  }
}
