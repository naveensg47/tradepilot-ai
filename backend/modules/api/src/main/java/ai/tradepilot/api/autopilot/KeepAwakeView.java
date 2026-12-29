package ai.tradepilot.api.autopilot;

import ai.tradepilot.execution.awake.ComputerSleep;
import ai.tradepilot.execution.awake.KeepAwakeState;
import java.time.Instant;
import java.util.Optional;

/**
 * Whether the app keeps this computer awake (ADR-0133), for the Autopilot page.
 *
 * @param state ON, NOT_NEEDED, SWITCHED_OFF, NOT_SUPPORTED or FAILED
 * @param lastSleep the latest sleep since the app started, or null
 */
public record KeepAwakeView(String state, LastSleepView lastSleep) {

  /**
   * One sleep.
   *
   * @param from when the computer fell asleep
   * @param to when it woke
   * @param seconds time asleep
   */
  public record LastSleepView(Instant from, Instant to, long seconds) {}

  /** Converts the service's state and the last sleep. */
  static KeepAwakeView from(KeepAwakeState state, Optional<ComputerSleep> last) {
    return new KeepAwakeView(
        state.name(),
        last.map(s -> new LastSleepView(s.from(), s.to(), s.asleep().toSeconds())).orElse(null));
  }
}
