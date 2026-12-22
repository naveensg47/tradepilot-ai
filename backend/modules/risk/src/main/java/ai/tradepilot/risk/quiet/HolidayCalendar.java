package ai.tradepilot.risk.quiet;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;

/**
 * The market holidays that make prices thin and jumpy (ADR-0119), worked out by rule for any year,
 * so nobody has to add dates each December. Pure functions.
 *
 * <p>Days are trading days: a trading day runs from 17:00 New York time the evening before to 17:00
 * on its own date, which is when gold and FX roll over.
 *
 * <p>The real gold market's hours come from CME's published schedule for 2026 and 2027: no session
 * on Christmas Day, New Year's Day and Good Friday, an early close at 13:45 on Christmas Eve and at
 * 14:45 on the day after Thanksgiving. US Monday holidays, when gold only halts for a few hours,
 * are left out on purpose: they are close to normal days.
 */
public final class HolidayCalendar {

  /** The clock the trading day rolls over on. */
  public static final ZoneId ZONE = ZoneId.of("America/New_York");

  /** New York time a trading day ends and the next begins. */
  public static final LocalTime ROLLOVER = LocalTime.of(17, 0);

  private static final LocalTime CHRISTMAS_EVE_CLOSE = LocalTime.of(13, 45);
  private static final LocalTime THANKSGIVING_FRIDAY_CLOSE = LocalTime.of(14, 45);

  /** Not instantiable. */
  private HolidayCalendar() {}

  /**
   * The trading day a moment belongs to.
   *
   * @param at the moment
   * @return the day's date
   */
  public static LocalDate tradingDay(Instant at) {
    var local = at.atZone(ZONE);
    return local.toLocalTime().isBefore(ROLLOVER)
        ? local.toLocalDate()
        : local.toLocalDate().plusDays(1);
  }

  /**
   * When a trading day ends.
   *
   * @param day the trading day
   * @return 17:00 New York time on its date
   */
  public static Instant endOf(LocalDate day) {
    return day.atTime(ROLLOVER).atZone(ZONE).toInstant();
  }

  /**
   * The holiday on a trading day.
   *
   * @param day the trading day
   * @return the holiday, or empty on a normal day
   */
  public static Optional<MarketHoliday> on(LocalDate day) {
    if (is(day, Month.DECEMBER, 25)) {
      return shut("Christmas Day");
    }
    if (is(day, Month.JANUARY, 1)) {
      return shut("New Year's Day");
    }
    Optional<MarketHoliday> observed = observed(day);
    if (observed.isPresent()) {
      return observed;
    }
    if (is(day, Month.DECEMBER, 24)) {
      return thin("Christmas Eve", CHRISTMAS_EVE_CLOSE);
    }
    if (is(day, Month.DECEMBER, 26)) {
      return thin("the day after Christmas", null);
    }
    if (is(day, Month.DECEMBER, 31)) {
      return thin("New Year's Eve", null);
    }
    if (day.equals(goodFriday(day.getYear()))) {
      // Gold has no session; crypto trades on, thinly.
      return Optional.of(new MarketHoliday("Good Friday", MarketHoliday.Kind.THIN, true, null));
    }
    LocalDate thanksgiving = thanksgiving(day.getYear());
    if (day.equals(thanksgiving)) {
      return thin("Thanksgiving", null);
    }
    if (day.equals(thanksgiving.plusDays(1))) {
      return thin("the day after Thanksgiving", THANKSGIVING_FRIDAY_CLOSE);
    }
    if (is(day, Month.JULY, 4)) {
      return thin("US Independence Day", null);
    }
    return Optional.empty();
  }

  /**
   * The weekday gold stays shut because the holiday itself falls on a weekend: Friday for a
   * Christmas on Saturday, Monday for a Christmas or New Year's Day on Sunday. (A New Year's Day on
   * Saturday is not moved.)
   */
  private static Optional<MarketHoliday> observed(LocalDate day) {
    boolean monday = day.getDayOfWeek() == DayOfWeek.MONDAY;
    boolean friday = day.getDayOfWeek() == DayOfWeek.FRIDAY;
    if (monday && is(day, Month.DECEMBER, 26) || friday && is(day, Month.DECEMBER, 24)) {
      return shut("Christmas (observed)");
    }
    if (monday && is(day, Month.JANUARY, 2)) {
      return shut("New Year's Day (observed)");
    }
    return Optional.empty();
  }

  /** A day nearly nobody trades. */
  private static Optional<MarketHoliday> shut(String name) {
    return Optional.of(new MarketHoliday(name, MarketHoliday.Kind.SHUT, true, null));
  }

  /** A thin day, with gold's early close when it has one. */
  private static Optional<MarketHoliday> thin(String name, LocalTime goldClose) {
    return Optional.of(new MarketHoliday(name, MarketHoliday.Kind.THIN, false, goldClose));
  }

  /** Whether a date is this day of the year. */
  private static boolean is(LocalDate day, Month month, int dayOfMonth) {
    return day.getMonth() == month && day.getDayOfMonth() == dayOfMonth;
  }

  /** The fourth Thursday of November. */
  static LocalDate thanksgiving(int year) {
    return LocalDate.of(year, Month.NOVEMBER, 1)
        .with(TemporalAdjusters.dayOfWeekInMonth(4, DayOfWeek.THURSDAY));
  }

  /** Two days before Easter Sunday (the anonymous Gregorian algorithm). */
  static LocalDate goodFriday(int year) {
    int a = year % 19;
    int b = year / 100;
    int c = year % 100;
    int d = b / 4;
    int e = b % 4;
    int f = (b + 8) / 25;
    int g = (b - f + 1) / 3;
    int h = (19 * a + b - d - g + 15) % 30;
    int i = c / 4;
    int k = c % 4;
    int l = (32 + 2 * e + 2 * i - h - k) % 7;
    int m = (a + 11 * h + 22 * l) / 451;
    int month = (h + l - 7 * m + 114) / 31;
    int day = (h + l - 7 * m + 114) % 31 + 1;
    return LocalDate.of(year, month, day).minusDays(2);
  }
}
