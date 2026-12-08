package ai.tradepilot.risk.discipline;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The daily reset at 00:00 in the account's time zone: daily counters restart, a lockout ends and
 * pending loosening changes take effect (ADR-0014 "tighten now, loosen tomorrow").
 */
public final class DailyReset {

  private DailyReset() {}

  /**
   * Returns the most recent reset at or before {@code now}.
   *
   * @param now current time
   * @param zone reset time zone
   * @return start of today in that zone
   */
  public static Instant last(Instant now, ZoneId zone) {
    return LocalDate.ofInstant(now, zone).atStartOfDay(zone).toInstant();
  }

  /**
   * Returns the next reset after {@code now}.
   *
   * @param now current time
   * @param zone reset time zone
   * @return start of tomorrow in that zone
   */
  public static Instant next(Instant now, ZoneId zone) {
    return LocalDate.ofInstant(now, zone).plusDays(1).atStartOfDay(zone).toInstant();
  }
}
