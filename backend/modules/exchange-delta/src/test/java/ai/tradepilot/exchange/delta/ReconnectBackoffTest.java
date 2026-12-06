package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link ReconnectBackoff}. */
class ReconnectBackoffTest {

  /** Always returns the largest allowed jitter, so delays equal the full exponential value. */
  private static final RandomGenerator MAX_JITTER =
      new RandomGenerator() {
        @Override
        public long nextLong() {
          return Long.MAX_VALUE;
        }

        @Override
        public long nextLong(long bound) {
          return bound - 1;
        }
      };

  @Test
  void doublesUntilTheCap() {
    ReconnectBackoff backoff =
        new ReconnectBackoff(Duration.ofSeconds(1), Duration.ofSeconds(30), MAX_JITTER);

    assertThat(backoff.delayFor(1)).isEqualTo(Duration.ofSeconds(1));
    assertThat(backoff.delayFor(2)).isEqualTo(Duration.ofSeconds(2));
    assertThat(backoff.delayFor(5)).isEqualTo(Duration.ofSeconds(16));
    assertThat(backoff.delayFor(6)).isEqualTo(Duration.ofSeconds(30));
    assertThat(backoff.delayFor(500)).isEqualTo(Duration.ofSeconds(30));
  }

  @Test
  void jitterKeepsAtLeastHalfTheDelay() {
    ReconnectBackoff backoff =
        new ReconnectBackoff(
            Duration.ofSeconds(1), Duration.ofSeconds(30), RandomGenerator.of("L64X128MixRandom"));

    for (int attempt = 1; attempt <= 10; attempt++) {
      Duration delay = backoff.delayFor(attempt);
      Duration full = Duration.ofSeconds(Math.min(30, 1L << (attempt - 1)));
      assertThat(delay).isBetween(full.dividedBy(2), full);
    }
  }

  @Test
  void rejectsAttemptZero() {
    ReconnectBackoff backoff = new ReconnectBackoff(Duration.ZERO, Duration.ZERO, MAX_JITTER);
    assertThatThrownBy(() -> backoff.delayFor(0)).isInstanceOf(IllegalArgumentException.class);
  }
}
