package ai.tradepilot.risk.sleep;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * Table {@code sleep_mode}: one account's sleep schedule and away time. Why the table exists: the
 * safer overnight limits and the end of a sleep in progress must survive a restart.
 *
 * @param scheduleEnabled whether the daily schedule is on
 * @param start daily start, local time
 * @param end daily end, local time; earlier than {@code start} means it runs overnight
 * @param awayUntil one-off end of an "I'm away until"; {@code null} when none
 * @param committedUntil end of the sleep in progress, fixed when it started; {@code null} when none
 */
public record SleepSettings(
    boolean scheduleEnabled,
    LocalTime start,
    LocalTime end,
    Instant awayUntil,
    Instant committedUntil) {

  /** Requires the two times, and that they differ. */
  public SleepSettings {
    Objects.requireNonNull(start, "start");
    Objects.requireNonNull(end, "end");
    if (start.equals(end)) {
      throw new IllegalArgumentException("Start and end must differ");
    }
  }

  /**
   * The end of the scheduled sleep that contains {@code now}, if the schedule is on and {@code now}
   * falls inside one. Handles schedules that cross midnight.
   *
   * @param now the moment
   * @param zone the trader's time zone
   * @return the end of that sleep
   */
  public Optional<Instant> scheduledEnd(Instant now, ZoneId zone) {
    if (!scheduleEnabled) {
      return Optional.empty();
    }
    LocalDate today = now.atZone(zone).toLocalDate();
    for (LocalDate day : new LocalDate[] {today.minusDays(1), today}) {
      ZonedDateTime from = day.atTime(start).atZone(zone);
      ZonedDateTime to = (end.isAfter(start) ? day : day.plusDays(1)).atTime(end).atZone(zone);
      if (!now.isBefore(from.toInstant()) && now.isBefore(to.toInstant())) {
        return Optional.of(to.toInstant());
      }
    }
    return Optional.empty();
  }

  /**
   * The next time the schedule starts a sleep, for the Settings page.
   *
   * @param now the moment
   * @param zone the trader's time zone
   * @return the next start, or empty when the schedule is off
   */
  public Optional<Instant> nextStart(Instant now, ZoneId zone) {
    if (!scheduleEnabled) {
      return Optional.empty();
    }
    ZonedDateTime candidate = now.atZone(zone).toLocalDate().atTime(start).atZone(zone);
    if (!candidate.toInstant().isAfter(now)) {
      candidate = candidate.plusDays(1);
    }
    return Optional.of(candidate.toInstant());
  }
}
