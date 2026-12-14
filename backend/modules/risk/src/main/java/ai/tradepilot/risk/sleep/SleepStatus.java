package ai.tradepilot.risk.sleep;

import java.time.Instant;

/**
 * Whether an account is in sleep mode now, and its set-up.
 *
 * @param asleep whether the safer limits apply now
 * @param until when the sleep in progress ends; {@code null} when not asleep
 * @param settings the stored schedule and away time
 * @param nextStart the next scheduled start; {@code null} when the schedule is off
 */
public record SleepStatus(
    boolean asleep, Instant until, SleepSettings settings, Instant nextStart) {

  /**
   * @param settings the stored set-up
   * @param nextStart the next scheduled start, or {@code null}
   * @return a status for an account that is awake
   */
  public static SleepStatus awake(SleepSettings settings, Instant nextStart) {
    return new SleepStatus(false, null, settings, nextStart);
  }
}
