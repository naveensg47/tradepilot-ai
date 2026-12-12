package ai.tradepilot.context.alerts;

import java.time.Duration;
import java.time.Instant;

/**
 * A high-impact release close to now (ADR-0047).
 *
 * @param event the release
 * @param state UPCOMING (within the alert window) or JUST_RELEASED
 * @param minutes minutes until (UPCOMING) or since (JUST_RELEASED) the release
 */
public record NewsAlert(WeekEvent event, State state, long minutes) {

  /** Where the release stands. */
  public enum State {
    /** Coming within the alert window. */
    UPCOMING,
    /** Released a short while ago. */
    JUST_RELEASED
  }

  /**
   * The alert for an event, if it is close enough.
   *
   * @param e the event
   * @param now now
   * @param before alert window before
   * @param after "just released" window
   * @return the alert, or {@code null}
   */
  static NewsAlert of(WeekEvent e, Instant now, Duration before, Duration after) {
    long until = Duration.between(now, e.time()).toMinutes();
    if (!e.time().isBefore(now) && !e.time().isAfter(now.plus(before))) {
      return new NewsAlert(e, State.UPCOMING, until);
    }
    if (e.time().isBefore(now) && !e.time().isBefore(now.minus(after))) {
      return new NewsAlert(e, State.JUST_RELEASED, -until);
    }
    return null;
  }

  /**
   * One line for the AI and the log.
   *
   * @return the line
   */
  public String line() {
    return state == State.UPCOMING
        ? "- HIGH-IMPACT NEWS ALERT: %s in %d min: expect a fast spike both ways and wide wicks;"
                .formatted(event.label(), minutes)
            + " a new entry now needs a stop beyond the likely spike, or wait for the release"
        : "- JUST RELEASED %d min ago: %s: the first reaction often reverses; trade the level that"
                .formatted(minutes, event.label())
            + " holds after the spike, not the spike itself";
  }
}
