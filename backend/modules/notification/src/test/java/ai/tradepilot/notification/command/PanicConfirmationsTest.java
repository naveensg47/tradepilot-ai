package ai.tradepilot.notification.command;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link PanicConfirmations}: fresh, random, single use. */
class PanicConfirmationsTest {

  private final CommandSettings settings =
      new CommandSettings(
          true, Duration.ofSeconds(25), Duration.ofSeconds(60), Duration.ofMinutes(2));

  @Test
  void aCodeWorksOnceAndCodesDiffer() {
    PanicConfirmations codes =
        new PanicConfirmations(
            settings, Clock.fixed(Instant.parse("2026-12-14T10:00:00Z"), ZoneOffset.UTC));
    String first = codes.issue();

    assertThat(codes.issue()).isNotEqualTo(first);
    assertThat(first).hasSize(12);
    assertThat(codes.use(first)).isTrue();
    assertThat(codes.use(first)).isFalse();
    assertThat(codes.use("never-issued")).isFalse();
  }
}
