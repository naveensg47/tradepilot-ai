package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Past moments are random, spread out, open and never asked twice (ADR-0137). */
class MomentPickerTest {

  private static final Instant FROM = Instant.parse("2026-07-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-20T00:00:00Z");
  private static final Duration GAP = Duration.ofHours(4);

  @Test
  void spreadsMomentsAndKeepsTheGapToEarlierTests() {
    List<Instant> first = pick(100, List.of(), 1);
    List<Instant> second = pick(100, first, 2);

    assertThat(first).hasSize(100).isSorted().allMatch(t -> t.getEpochSecond() % 900 == 0);
    assertThat(second).hasSize(100);
    List<Instant> all = Stream.concat(first.stream(), second.stream()).sorted().toList();
    for (int i = 1; i < all.size(); i++) {
      assertThat(Duration.between(all.get(i - 1), all.get(i))).isGreaterThanOrEqualTo(GAP);
    }
    assertThat(all).allMatch(MomentPickerTest::weekday);
    // Both halves of the period are covered.
    Instant middle = Instant.parse("2026-09-25T00:00:00Z");
    assertThat(first.stream().filter(t -> t.isBefore(middle)).count()).isBetween(40L, 60L);
  }

  @Test
  void aFullPeriodGivesFewerInsteadOfOverlapping() {
    assertThat(
            MomentPicker.pick(
                FROM, FROM.plus(Duration.ofDays(1)), 50, GAP, List.of(), t -> true, new Random(3)))
        .hasSizeBetween(3, 7);
    assertThat(pick(0, List.of(), 1)).isEmpty();
    assertThat(MomentPicker.pick(TO, FROM, 5, GAP, List.of(), t -> true, new Random(1))).isEmpty();
  }

  private static List<Instant> pick(int count, List<Instant> used, long seed) {
    return MomentPicker.pick(
        FROM, TO, count, GAP, used, MomentPickerTest::weekday, new Random(seed));
  }

  private static boolean weekday(Instant t) {
    DayOfWeek day = t.atZone(ZoneOffset.UTC).getDayOfWeek();
    return day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY;
  }
}
