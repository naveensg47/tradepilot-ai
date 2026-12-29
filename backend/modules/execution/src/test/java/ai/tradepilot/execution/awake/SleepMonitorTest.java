package ai.tradepilot.execution.awake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link SleepMonitor}: sleep, not a slow app; short wake-ups join one sleep. */
class SleepMonitorTest {

  private static final Instant START = Instant.parse("2026-12-24T20:37:00Z");

  private final KeepAwakeSettings settings =
      new KeepAwakeSettings(true, "none", Duration.ofSeconds(60), Duration.ofSeconds(90));
  private final Clock clock = mock(Clock.class);
  private Instant wall = START;
  private long awake;
  private SleepMonitor monitor;

  @BeforeEach
  void setUp() {
    when(clock.instant()).thenAnswer(i -> wall);
    monitor = new SleepMonitor(settings, clock, () -> awake);
  }

  @Test
  void aSleepIsReportedOnceTheComputerStaysAwake() {
    asleep(Duration.ofMinutes(45));
    monitor.beat();
    assertThat(monitor.toReport()).isEmpty();

    awake(Duration.ofSeconds(90));

    ComputerSleep sleep = monitor.toReport().orElseThrow();
    assertThat(sleep)
        .isEqualTo(
            new ComputerSleep(START, START.plus(Duration.ofMinutes(45)), Duration.ofMinutes(45)));
    monitor.reported(sleep);
    assertThat(monitor.toReport()).isEmpty();
    assertThat(monitor.lastSleep()).contains(sleep);
  }

  @Test
  void shortWakeUpsAreOneSleep() {
    asleep(Duration.ofMinutes(15));
    monitor.beat();
    awake(Duration.ofSeconds(40));
    asleep(Duration.ofMinutes(15));
    monitor.beat();
    awake(Duration.ofSeconds(90));

    ComputerSleep sleep = monitor.toReport().orElseThrow();
    assertThat(sleep.asleep()).isEqualTo(Duration.ofMinutes(30));
    assertThat(sleep.from()).isEqualTo(START);
    assertThat(monitor.lastSleep()).contains(sleep);
  }

  @Test
  void aSleepIsKnownRightAfterWakingWithoutWaitingForABeat() {
    asleep(Duration.ofMinutes(15));

    assertThat(monitor.lastSleep()).isPresent();
  }

  @Test
  void aFrozenAppIsNotSleep() {
    awake(Duration.ofMinutes(10));

    assertThat(monitor.lastSleep()).isEmpty();
  }

  @Test
  void aMomentAsleepIsIgnored() {
    asleep(Duration.ofSeconds(30));
    monitor.beat();

    assertThat(monitor.lastSleep()).isEmpty();
  }

  @Test
  void aSleepThatStartedWhileReportingIsKept() {
    asleep(Duration.ofMinutes(5));
    monitor.beat();
    awake(Duration.ofSeconds(90));
    ComputerSleep first = monitor.toReport().orElseThrow();
    asleep(Duration.ofMinutes(5));
    monitor.beat();

    monitor.reported(first);
    awake(Duration.ofSeconds(90));

    assertThat(monitor.toReport().orElseThrow().asleep()).isEqualTo(Duration.ofMinutes(10));
  }

  /** Only the wall clock moves. */
  private void asleep(Duration d) {
    wall = wall.plus(d);
  }

  /** Both clocks move, then a beat. */
  private void awake(Duration d) {
    wall = wall.plus(d);
    awake += d.toNanos();
    monitor.beat();
  }
}
