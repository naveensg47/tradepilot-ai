package ai.tradepilot.exchange.delta;

import java.time.Duration;
import java.util.random.RandomGenerator;

/**
 * Exponential backoff with "equal jitter" for reconnect attempts.
 *
 * <p>The base delay doubles per failed attempt up to a cap. Half of it is fixed and half is random,
 * so many clients that lost the connection at the same moment do not all reconnect at the same
 * instant (the "thundering herd" problem), while each still waits a meaningful minimum.
 */
final class ReconnectBackoff {

  private final Duration initial;
  private final Duration max;
  private final RandomGenerator random;

  /**
   * @param initial delay for the first attempt
   * @param max cap for any attempt
   * @param random jitter source; tests pass a fixed one
   */
  ReconnectBackoff(Duration initial, Duration max, RandomGenerator random) {
    this.initial = initial;
    this.max = max;
    this.random = random;
  }

  /**
   * Returns how long to wait before the given attempt.
   *
   * @param attempt 1 for the first retry, 2 for the second, and so on
   * @return a delay between half of the capped exponential delay and the full capped delay
   */
  Duration delayFor(int attempt) {
    if (attempt < 1) {
      throw new IllegalArgumentException("attempt must be >= 1");
    }
    long capMillis = max.toMillis();
    long exponential = initial.toMillis() << Math.min(attempt - 1, 20);
    long base = Math.min(capMillis, exponential < 0 ? capMillis : exponential);
    long half = base / 2;
    long jitter = half == 0 ? 0 : random.nextLong(half + 1);
    return Duration.ofMillis(base - half + jitter);
  }
}
