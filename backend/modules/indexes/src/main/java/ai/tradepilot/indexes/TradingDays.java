package ai.tradepilot.indexes;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;

/**
 * When the Indian stock exchanges trade: weekdays 9:15 to 15:30 India time, except holidays. A day
 * counts as over a little later, when the feed has its final price.
 */
final class TradingDays {

  /** India has one time zone and no daylight saving. */
  static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

  private static final LocalTime OPEN = LocalTime.of(9, 15);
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
}
