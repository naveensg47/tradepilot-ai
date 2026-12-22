package ai.tradepilot.risk.quiet;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A holiday and what the autopilot does on it (ADR-0119).
 *
 * @param name the holiday
 * @param day its trading day
 * @param action half size or no new trades
 * @param startsAt when its trading day starts
 * @param endsAt when its trading day ends
 */
public record HolidayStatus(
    String name, LocalDate day, HolidayAction action, Instant startsAt, Instant endsAt) {

  /** Returns {@code true} when new trades risk half as much. */
  public boolean halfSize() {
    return action == HolidayAction.HALF_SIZE;
  }

  /** Returns {@code true} when no new trades are taken. */
  public boolean pauses() {
    return action == HolidayAction.PAUSE;
  }
}
