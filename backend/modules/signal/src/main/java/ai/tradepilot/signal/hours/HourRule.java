package ai.tradepilot.signal.hours;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.Set;

/**
 * The tested rules that trade at one hour of the day (ADR-0209). Each compares the price at its
 * hour with an earlier one and trades with or against that move until a later hour. All times are
 * New York's, because the markets follow them through summer and winter time. The numbers are fixed
 * here: changing one starts a different, untested rule.
 */
public enum HourRule {

  /**
   * The world's gold market pauses from 17:00 to 18:00. Delta's gold keeps trading and drifts; when
   * the pause ends it mostly comes back.
   */
  GOLD_NIGHT_RETURN(
      "XAUTUSD",
      LocalTime.of(17, 55),
      55,
      LocalTime.of(18, 30),
      false,
      EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
      new Limits(0.05, 0.3, 0.6, false),
      new Costs(0.034, 0.01)),

  /** At the US stock market's open, Bitcoin often gives back a big move of the 4 hours before. */
  BITCOIN_OPEN_TURN(
      "BTCUSD",
      LocalTime.of(9, 30),
      240,
      LocalTime.of(13, 30),
      false,
      EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
      new Limits(0.8, 0.5, 0, true),
      new Costs(0.138, 0.015)),

  /** A big Bitcoin move of 09:00 to 11:00, the busiest hours, more often goes on than back. */
  BITCOIN_LATE_MORNING(
      "BTCUSD",
      LocalTime.of(11, 0),
      120,
      LocalTime.of(15, 0),
      true,
      EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
      new Limits(0.8, 0.5, 0, true),
      new Costs(0.138, 0.015));

  /** The clock all rules follow. */
  static final ZoneId ZONE = ZoneId.of("America/New_York");

  /**
   * How big a move must be, and where the trade ends.
   *
   * @param minMove smallest move traded: percent of the price, or a share of the usual move in that
   *     time
   * @param stop stop distance: percent of the price, or a share of the usual day range
   * @param target target distance in percent of the price; 0 = none, only the hour ends it
   * @param byUsualRange whether move and stop are measured by the market's usual day range
   */
  record Limits(double minMove, double stop, double target, boolean byUsualRange) {}

  /**
   * What a practice trade pays, percent of the price.
   *
   * @param roundTrip fees with tax and the price gap, in and out
   * @param stopSlip extra loss when the stop ends it
   */
  record Costs(double roundTrip, double stopSlip) {}

  private final String symbol;
  private final LocalTime start;
  private final int lookBackMinutes;
  private final LocalTime end;
  private final boolean withMove;
  private final Set<DayOfWeek> days;
  private final Limits limits;
  private final Costs costs;

  HourRule(
      String symbol,
      LocalTime start,
      int lookBackMinutes,
      LocalTime end,
      boolean withMove,
      Set<DayOfWeek> days,
      Limits limits,
      Costs costs) {
    this.symbol = symbol;
    this.start = start;
    this.lookBackMinutes = lookBackMinutes;
    this.end = end;
    this.withMove = withMove;
    this.days = days;
    this.limits = limits;
    this.costs = costs;
  }

  /** The market it trades. */
  public String symbol() {
    return symbol;
  }

  /** How far back the move is measured, in minutes. */
  int lookBackMinutes() {
    return lookBackMinutes;
  }

  /** Whether it trades with the move; otherwise against it. */
  boolean withMove() {
    return withMove;
  }

  /** Smallest move, stop and target. */
  Limits limits() {
    return limits;
  }

  /** What a practice trade pays. */
  Costs costs() {
    return costs;
  }

  /**
   * Whether the rule trades on a day.
   *
   * @param day a New York day
   */
  boolean tradesOn(LocalDate day) {
    return days.contains(day.getDayOfWeek());
  }

  /**
   * When it decides on a day.
   *
   * @param day a New York day
   */
  public ZonedDateTime startOn(LocalDate day) {
    return day.atTime(start).atZone(ZONE);
  }

  /**
   * When its trade of a day is over at the latest.
   *
   * @param day a New York day
   */
  public ZonedDateTime endOn(LocalDate day) {
    return day.atTime(end).atZone(ZONE);
  }
}
