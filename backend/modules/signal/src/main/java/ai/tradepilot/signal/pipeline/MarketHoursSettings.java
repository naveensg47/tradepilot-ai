package ai.tradepilot.signal.pipeline;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Weekly closures of the markets behind some instruments, bound from {@code
 * tradepilot.signal.market-hours.*} (ADR-0029). Delta's gold perpetual trades all weekend, but real
 * gold markets close from Friday 17:00 to Sunday 18:00 New York time; weekend candles are thin and
 * drift, so the autopilot stays out of them.
 *
 * @param weekly closures by instrument symbol; instruments not listed never close
 */
@ConfigurationProperties("tradepilot.signal.market-hours")
public record MarketHoursSettings(Map<String, WeeklyClosure> weekly) {

  /** Copies the map. */
  public MarketHoursSettings {
    weekly = weekly == null ? Map.of() : Map.copyOf(weekly);
  }

  /**
   * One weekly closure, in the market's own time zone (so daylight saving is handled).
   *
   * @param zone the market's time zone, for example {@code America/New_York}
   * @param closeDay day the market closes
   * @param closeTime time it closes
   * @param openDay day it opens again
   * @param openTime time it opens again
   */
  public record WeeklyClosure(
      ZoneId zone, DayOfWeek closeDay, LocalTime closeTime, DayOfWeek openDay, LocalTime openTime) {

    /** Validates the fields. */
    public WeeklyClosure {
      Objects.requireNonNull(zone, "zone");
      Objects.requireNonNull(closeDay, "closeDay");
      Objects.requireNonNull(closeTime, "closeTime");
      Objects.requireNonNull(openDay, "openDay");
      Objects.requireNonNull(openTime, "openTime");
    }
  }
}
