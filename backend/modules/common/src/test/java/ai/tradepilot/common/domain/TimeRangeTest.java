package ai.tradepilot.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Tests of {@link TimeRange}. */
class TimeRangeTest {

  private static final Instant FROM = Instant.parse("2026-12-20T18:30:00Z");
  private static final Instant TO = Instant.parse("2026-12-21T18:30:00Z");

  @Test
  void includesTheStartAndLeavesOutTheEnd() {
    TimeRange day = new TimeRange(FROM, TO);

    assertThat(day.contains(FROM)).isTrue();
    assertThat(day.contains(TO.minusMillis(1))).isTrue();
    assertThat(day.contains(TO)).isFalse();
    assertThat(day.contains(FROM.minusMillis(1))).isFalse();
  }

  @Test
  void anOpenEndHasNoLimit() {
    assertThat(TimeRange.ANY.contains(Instant.EPOCH)).isTrue();
    assertThat(new TimeRange(FROM, null).contains(TO.plusSeconds(1))).isTrue();
    assertThat(new TimeRange(null, TO).contains(Instant.EPOCH)).isTrue();
  }

  @Test
  void rejectsARangeThatEndsBeforeItStarts() {
    assertThatThrownBy(() -> new TimeRange(TO, FROM)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new TimeRange(FROM, FROM))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
