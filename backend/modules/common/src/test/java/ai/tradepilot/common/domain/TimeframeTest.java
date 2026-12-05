package ai.tradepilot.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link Timeframe} boundary arithmetic. */
class TimeframeTest {

  @Test
  void floorAlignsToEpochBoundaries() {
    Instant t = Instant.parse("2026-12-02T10:37:12Z");
    assertThat(Timeframe.M15.floor(t)).isEqualTo(Instant.parse("2026-12-02T10:30:00Z"));
    assertThat(Timeframe.H1.floor(t)).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
    assertThat(Timeframe.H4.floor(t)).isEqualTo(Instant.parse("2026-12-02T08:00:00Z"));
  }

  @Test
  void lastClosedOpenTimeIsPreviousCandle() {
    Instant now = Instant.parse("2026-12-02T11:00:05Z");
    assertThat(Timeframe.H1.lastClosedOpenTime(now))
        .isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void isClosedIncludesExactBoundary() {
    Instant open = Instant.parse("2026-12-02T10:00:00Z");
    assertThat(Timeframe.H1.isClosed(open, Instant.parse("2026-12-02T11:00:00Z"))).isTrue();
    assertThat(Timeframe.H1.isClosed(open, Instant.parse("2026-12-02T10:59:59Z"))).isFalse();
  }

  @Test
  void fromCodeIsCaseInsensitiveAndRejectsUnknown() {
    assertThat(Timeframe.fromCode("1H")).isEqualTo(Timeframe.H1);
    assertThatThrownBy(() -> Timeframe.fromCode("2y")).isInstanceOf(IllegalArgumentException.class);
  }
}
