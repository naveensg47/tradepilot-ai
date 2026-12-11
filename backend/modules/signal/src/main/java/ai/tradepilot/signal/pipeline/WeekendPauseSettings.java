package ai.tradepilot.signal.pipeline;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The weekend pause for every instrument, under {@code tradepilot.signal.weekend-pause} (ADR-0048).
 * The trader's switch in Settings overrides {@code enabled}.
 *
 * @param enabled on until the trader switches it off
 * @param window the weekend, in New York time by default (when gold and FX close)
 */
@ConfigurationProperties("tradepilot.signal.weekend-pause")
public record WeekendPauseSettings(
    @DefaultValue("true") boolean enabled, MarketHoursSettings.WeeklyClosure window) {

  /** Friday 17:00 to Sunday 18:00 New York time unless configured. */
  public WeekendPauseSettings {
    window =
        window == null
            ? new MarketHoursSettings.WeeklyClosure(
                ZoneId.of("America/New_York"),
                DayOfWeek.FRIDAY,
                LocalTime.of(17, 0),
                DayOfWeek.SUNDAY,
                LocalTime.of(18, 0))
            : window;
  }
}
