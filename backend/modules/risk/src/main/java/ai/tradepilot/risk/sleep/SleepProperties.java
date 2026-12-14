package ai.tradepilot.risk.sleep;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sleep mode settings, bound from {@code tradepilot.sleep.*} (ADR-0052). The trader's own schedule
 * is stored per account; these are the defaults and limits.
 *
 * @param zone time zone of the schedule (the trader's)
 * @param defaultStart start shown before the trader sets a schedule
 * @param defaultEnd end shown before the trader sets a schedule
 * @param maxAway the furthest an "away until" may be
 */
@ConfigurationProperties("tradepilot.sleep")
public record SleepProperties(
    @DefaultValue("Asia/Kolkata") ZoneId zone,
    @DefaultValue("23:30") LocalTime defaultStart,
    @DefaultValue("07:00") LocalTime defaultEnd,
    @DefaultValue("7d") Duration maxAway) {

  /**
   * @return the built-in defaults, for tests
   */
  public static SleepProperties defaults() {
    return new SleepProperties(
        ZoneId.of("Asia/Kolkata"), LocalTime.of(23, 30), LocalTime.of(7, 0), Duration.ofDays(7));
  }
}
