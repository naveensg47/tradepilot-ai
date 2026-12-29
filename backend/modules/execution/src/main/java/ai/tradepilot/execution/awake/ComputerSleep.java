package ai.tradepilot.execution.awake;

import java.time.Duration;
import java.time.Instant;

/**
 * One stretch in which the computer slept, with any short wake-ups inside it.
 *
 * @param from when it fell asleep, to within a few seconds
 * @param to when it woke for good
 * @param asleep time really spent asleep; less than {@code to - from} when it woke in between
 */
public record ComputerSleep(Instant from, Instant to, Duration asleep) {

  /**
   * Joins a later sleep to this one.
   *
   * @param later the sleep that followed
   * @return both as one stretch
   */
  ComputerSleep and(ComputerSleep later) {
    return new ComputerSleep(from, later.to, asleep.plus(later.asleep));
  }
}
