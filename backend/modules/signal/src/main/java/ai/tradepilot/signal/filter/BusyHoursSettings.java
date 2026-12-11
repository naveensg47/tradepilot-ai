package ai.tradepilot.signal.filter;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Busy-hours settings, bound from {@code tradepilot.signal.busy-hours.*} (ADR-0033). Trades of a
 * listed style are only opened while at least one session is open.
 *
 * @param enabled {@code true} turns the filter on; off by default (scalps at any hour, 2026-12-11)
 * @param styles styles that wait for busy hours
 * @param sessions the busy sessions; empty means the defaults (London and New York, weekdays)
 */
@ConfigurationProperties("tradepilot.signal.busy-hours")
public record BusyHoursSettings(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("SCALP") Set<TradingStyle> styles,
    List<Session> sessions) {

  /** Copies the collections and fills in the default sessions. */
  public BusyHoursSettings {
    styles = styles == null ? Set.of() : Set.copyOf(styles);
    sessions = sessions == null || sessions.isEmpty() ? defaultSessions() : List.copyOf(sessions);
  }

  /** The filter switched on for Scalp, London 08:00-17:00 and New York 08:00-17:00 on weekdays. */
  public static BusyHoursSettings defaults() {
    return new BusyHoursSettings(true, Set.of(TradingStyle.SCALP), List.of());
  }

  /** London and New York, 08:00 to 17:00 local time, Monday to Friday. */
  static List<Session> defaultSessions() {
    Set<DayOfWeek> weekdays = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    return List.of(
        new Session(
            "London",
            ZoneId.of("Europe/London"),
            LocalTime.of(8, 0),
            LocalTime.of(17, 0),
            weekdays),
        new Session(
            "New York",
            ZoneId.of("America/New_York"),
            LocalTime.of(8, 0),
            LocalTime.of(17, 0),
            weekdays));
  }

  /**
   * Tells whether trades of this style wait for busy hours.
   *
   * @param style the instrument's trading style
   * @return {@code true} when on and the style is listed
   */
  public boolean appliesTo(TradingStyle style) {
    return enabled && styles.contains(style);
  }

  /**
   * One busy session in its own city's time, so daylight saving is handled.
   *
   * @param name shown to the trader, for example {@code London}
   * @param zone the city's time zone
   * @param open local opening time
   * @param close local closing time, after {@code open}
   * @param days days it opens; empty means Monday to Friday
   */
  public record Session(
      String name, ZoneId zone, LocalTime open, LocalTime close, Set<DayOfWeek> days) {

    /** Validates the fields. */
    public Session {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(zone, "zone");
      Objects.requireNonNull(open, "open");
      Objects.requireNonNull(close, "close");
      if (!open.isBefore(close)) {
        throw new IllegalArgumentException("Session " + name + ": open must be before close");
      }
      days =
          days == null || days.isEmpty()
              ? EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
              : EnumSet.copyOf(days);
    }
  }
}
