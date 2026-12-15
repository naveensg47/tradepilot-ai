package ai.tradepilot.backtest.dayreplay;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Day replay settings, under {@code tradepilot.day-replay} (ADR-0066).
 *
 * @param zone the trader's time zone: a "day" runs from midnight to midnight here
 * @param maxDaysBack oldest day that can be replayed, in days before today (1-minute history is
 *     fetched for it the first time)
 */
@ConfigurationProperties("tradepilot.day-replay")
public record DayReplaySettings(
    @DefaultValue("Asia/Kolkata") ZoneId zone, @DefaultValue("30") int maxDaysBack) {

  /** Keeps the range sensible. */
  public DayReplaySettings {
    zone = zone == null ? ZoneId.of("Asia/Kolkata") : zone;
    maxDaysBack = Math.clamp(maxDaysBack, 1, 90);
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in application.yml
   */
  public static DayReplaySettings defaults() {
    return new DayReplaySettings(ZoneId.of("Asia/Kolkata"), 30);
  }
}
