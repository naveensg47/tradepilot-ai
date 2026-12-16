package ai.tradepilot.signal.openingbell;

import java.math.BigDecimal;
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
 * Opening-bell settings, bound from {@code tradepilot.signal.opening-bell.*} (ADR-0074).
 *
 * @param enabled {@code true} turns the setup on
 * @param symbols instruments it watches
 * @param sessions the opens it watches; empty means London 08:00 and New York 09:30, weekdays
 * @param rangeMinutes the opening range is the high and low of this many minutes after the open
 * @param windowMinutes after the range, setups are taken for this many minutes
 * @param breakoutBuffer a breakout must close this share of the range's height beyond it
 * @param minBodyShare a breakout or fake-out candle's body is at least this share of its range
 */
@ConfigurationProperties("tradepilot.signal.opening-bell")
public record OpeningBellSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> symbols,
    List<Session> sessions,
    @DefaultValue("15") int rangeMinutes,
    @DefaultValue("30") int windowMinutes,
    @DefaultValue("0.1") BigDecimal breakoutBuffer,
    @DefaultValue("0.5") BigDecimal minBodyShare) {

  /** Copies the lists, fills in the default opens and checks the numbers. */
  public OpeningBellSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    sessions = sessions == null || sessions.isEmpty() ? defaultSessions() : List.copyOf(sessions);
    if (rangeMinutes < 5 || rangeMinutes % 5 != 0 || windowMinutes < 5 || windowMinutes % 5 != 0) {
      throw new IllegalArgumentException(
          "opening-bell range-minutes and window-minutes must be whole 5 minute candles");
    }
    breakoutBuffer = breakoutBuffer == null ? new BigDecimal("0.1") : breakoutBuffer;
    minBodyShare = minBodyShare == null ? new BigDecimal("0.5") : minBodyShare;
  }

  /** The defaults, for tests: on for gold and Bitcoin, 15 minute range, 30 minute window. */
  public static OpeningBellSettings defaults() {
    return new OpeningBellSettings(
        true,
        List.of("XAUTUSD", "BTCUSD"),
        List.of(),
        15,
        30,
        new BigDecimal("0.1"),
        new BigDecimal("0.5"));
  }

  /** London 08:00 and New York 09:30 local time, Monday to Friday. */
  static List<Session> defaultSessions() {
    Set<DayOfWeek> weekdays = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    return List.of(
        new Session("London open", ZoneId.of("Europe/London"), LocalTime.of(8, 0), weekdays),
        new Session("New York open", ZoneId.of("America/New_York"), LocalTime.of(9, 30), weekdays));
  }

  /**
   * Tells whether the setup watches an instrument.
   *
   * @param symbol instrument symbol
   * @return {@code true} when on and listed
   */
  public boolean covers(String symbol) {
    return enabled && symbols.contains(symbol);
  }

  /**
   * One market open, in its own city's time so daylight saving is handled.
   *
   * @param name shown to the trader, for example {@code London open}
   * @param zone the city's time zone
   * @param open local opening time, on a 5 minute boundary
   * @param days days it opens; empty means Monday to Friday
   */
  public record Session(String name, ZoneId zone, LocalTime open, Set<DayOfWeek> days) {

    /** Validates the fields. */
    public Session {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(zone, "zone");
      Objects.requireNonNull(open, "open");
      if (open.getMinute() % 5 != 0 || open.getSecond() != 0) {
        throw new IllegalArgumentException(name + " must open on a 5 minute boundary");
      }
      days =
          days == null || days.isEmpty()
              ? EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
              : EnumSet.copyOf(days);
    }
  }
}
