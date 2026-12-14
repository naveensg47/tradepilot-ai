package ai.tradepilot.risk.sleep;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link SleepMode} and {@link SleepSettings}: windows, and never ending early. */
class SleepModeTest {

  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
  private static final UUID USER = UUID.randomUUID();
  // 00:30 IST on 15 Dec: inside a 23:30-07:00 schedule.
  private static final Instant NIGHT = Instant.parse("2026-12-14T19:00:00Z");

  private final InMemorySleepModeRepository repository = new InMemorySleepModeRepository();
  private final MovableClock clock = new MovableClock(NIGHT);
  private final SleepMode sleep = new SleepMode(repository, SleepProperties.defaults(), clock);

  @Test
  void anOvernightScheduleCoversBothSidesOfMidnight() {
    SleepSettings s = new SleepSettings(true, LocalTime.of(23, 30), LocalTime.of(7, 0), null, null);

    assertThat(s.scheduledEnd(NIGHT, IST)).contains(Instant.parse("2026-12-15T01:30:00Z"));
    assertThat(s.scheduledEnd(Instant.parse("2026-12-14T18:05:00Z"), IST))
        .as("23:35 IST the evening before")
        .contains(Instant.parse("2026-12-15T01:30:00Z"));
    assertThat(s.scheduledEnd(Instant.parse("2026-12-14T06:00:00Z"), IST))
        .as("11:30 IST")
        .isEmpty();
    assertThat(s.nextStart(Instant.parse("2026-12-14T06:00:00Z"), IST))
        .contains(Instant.parse("2026-12-14T18:00:00Z"));
  }

  @Test
  void aDaytimeScheduleWorksToo() {
    SleepSettings s = new SleepSettings(true, LocalTime.of(9, 0), LocalTime.of(17, 0), null, null);

    assertThat(s.scheduledEnd(Instant.parse("2026-12-14T06:00:00Z"), IST))
        .contains(Instant.parse("2026-12-14T11:30:00Z"));
    assertThat(s.scheduledEnd(NIGHT, IST)).isEmpty();
  }

  @Test
  void theScheduleIsOffUntilSwitchedOn() {
    assertThat(sleep.status(USER).asleep()).isFalse();

    SleepStatus on = sleep.setSchedule(USER, true, LocalTime.of(23, 30), LocalTime.of(7, 0));

    assertThat(on.asleep()).as("starting is immediate").isTrue();
    assertThat(on.until()).isEqualTo(Instant.parse("2026-12-15T01:30:00Z"));
  }

  @Test
  void switchingTheScheduleOffDoesNotEndTheSleepInProgress() {
    sleep.setSchedule(USER, true, LocalTime.of(23, 30), LocalTime.of(7, 0));

    SleepStatus off = sleep.setSchedule(USER, false, LocalTime.of(23, 30), LocalTime.of(7, 0));
    assertThat(off.asleep()).isTrue();
    assertThat(off.until()).isEqualTo(Instant.parse("2026-12-15T01:30:00Z"));

    clock.set(Instant.parse("2026-12-15T01:30:00Z"));
    assertThat(sleep.status(USER).asleep()).as("ends at the fixed time").isFalse();
  }

  @Test
  void awayUntilCanBeLengthenedButNotShortened() {
    sleep.awayUntil(USER, NIGHT.plus(Duration.ofHours(10)));
    assertThat(sleep.awayUntil(USER, NIGHT.plus(Duration.ofHours(12))).until())
        .isEqualTo(NIGHT.plus(Duration.ofHours(12)));

    SleepStatus cleared = sleep.awayUntil(USER, null);

    assertThat(cleared.asleep()).isTrue();
    assertThat(cleared.until()).isEqualTo(NIGHT.plus(Duration.ofHours(12)));
  }

  @Test
  void awayUntilMustBeSoonAndInTheFuture() {
    assertThatThrownBy(() -> sleep.awayUntil(USER, NIGHT.minusSeconds(1)))
        .hasMessageContaining("future");
    assertThatThrownBy(() -> sleep.awayUntil(USER, NIGHT.plus(Duration.ofDays(8))))
        .hasMessageContaining("7 days");
  }

  @Test
  void startAndEndMustDiffer() {
    assertThatThrownBy(() -> sleep.setSchedule(USER, true, LocalTime.of(7, 0), LocalTime.of(7, 0)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** A clock the test moves by hand. */
  private static final class MovableClock extends Clock {
    private Instant now;

    MovableClock(Instant start) {
      now = start;
    }

    void set(Instant at) {
      now = at;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
