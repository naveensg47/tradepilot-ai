package ai.tradepilot.backtest.research.engine;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * The discipline limits and market hours a research replay must respect, so a strategy is judged on
 * the trades the autopilot would really be allowed to take (ADR-0030).
 *
 * @param maxTradesPerDay entries allowed per trading day
 * @param dailyLossR net loss of the day in R after which no more entries that day ({@code
 *     dailyLossPct / riskPct}); wins offset losses, as in the live discipline layer (R12)
 * @param lossStreak losses in a row that start a break
 * @param cooldownSeconds length of that break
 * @param resetZone zone whose midnight starts a trading day
 * @param weekendClosed skip entries while the underlying market is shut (gold: Friday 17:00 to
 *     Sunday 18:00 New York time)
 */
public record TradingRules(
    int maxTradesPerDay,
    double dailyLossR,
    int lossStreak,
    long cooldownSeconds,
    ZoneId resetZone,
    boolean weekendClosed) {

  private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
  private static final LocalTime CLOSE = LocalTime.of(17, 0);
  private static final LocalTime REOPEN = LocalTime.of(18, 0);

  /** Rejects limits that would allow nothing. */
  public TradingRules {
    if (maxTradesPerDay < 1 || dailyLossR <= 0 || lossStreak < 1 || cooldownSeconds < 0) {
      throw new IllegalArgumentException("Invalid trading rules");
    }
  }

  /**
   * Is the underlying market shut at this time? Only when {@link #weekendClosed()}.
   *
   * @param epochSecond time
   * @return {@code true} between Friday 17:00 and Sunday 18:00 New York time
   */
  public boolean marketClosed(long epochSecond) {
    if (!weekendClosed) {
      return false;
    }
    ZonedDateTime ny = Instant.ofEpochSecond(epochSecond).atZone(NEW_YORK);
    DayOfWeek day = ny.getDayOfWeek();
    LocalTime time = ny.toLocalTime();
    return (day == DayOfWeek.FRIDAY && !time.isBefore(CLOSE))
        || day == DayOfWeek.SATURDAY
        || (day == DayOfWeek.SUNDAY && time.isBefore(REOPEN));
  }

  /**
   * Trading day number of a time, in the reset zone.
   *
   * @param epochSecond time
   * @return days since the epoch in the reset zone
   */
  public long day(long epochSecond) {
    return Instant.ofEpochSecond(epochSecond).atZone(resetZone).toLocalDate().toEpochDay();
  }
}
