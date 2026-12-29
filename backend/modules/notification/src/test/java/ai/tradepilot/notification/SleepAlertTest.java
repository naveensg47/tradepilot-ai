package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.execution.awake.ComputerSleep;
import ai.tradepilot.execution.awake.KeepAwakeService;
import ai.tradepilot.execution.awake.SleepMonitor;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link SleepAlert}: one clear message per sleep, and never a stream of them. */
class SleepAlertTest {

  private static final ComputerSleep SLEEP =
      new ComputerSleep(
          Instant.parse("2026-12-23T04:00:00Z"),
          Instant.parse("2026-12-23T10:54:00Z"),
          Duration.ofMinutes(414));

  private final FakeChannel channel = new FakeChannel();
  private final SleepMonitor monitor = mock(SleepMonitor.class);
  private final KeepAwakeService keepAwake = mock(KeepAwakeService.class);
  private final Clock clock = mock(Clock.class);
  private Instant now = Instant.parse("2026-12-23T10:56:00Z");
  private SleepAlert alert;

  @BeforeEach
  void setUp() {
    when(clock.instant()).thenAnswer(i -> now);
    when(monitor.toReport()).thenReturn(Optional.of(SLEEP));
    when(keepAwake.autopilotOn()).thenReturn(true);
    AlertService alerts =
        new AlertService(
            channel,
            new InMemoryAlertPreferences(),
            TestSettings.settings(),
            new QuietHours(() -> false),
            clock);
    alert = new SleepAlert(monitor, keepAwake, alerts, TestSettings.settings(), clock);
  }

  @Test
  void saysHowLongAndWhenInTheTradersTime() {
    alert.check();

    assertThat(channel.sent)
        .singleElement()
        .asString()
        .startsWith("💤 Your Mac slept for 6 h 54 min between 9:30 AM and 4:24 PM.")
        .contains("no new trades", "keep the lid open");
    verify(monitor).reported(SLEEP);
  }

  @Test
  void addsTheDayWhenItSleptPastMidnight() {
    assertThat(
            alert.text(
                new ComputerSleep(
                    Instant.parse("2026-12-24T18:00:00Z"),
                    Instant.parse("2026-12-24T20:00:00Z"),
                    Duration.ofHours(2))))
        .contains("2 h 0 min between 24 Dec, 11:30 PM and 25 Dec, 1:30 AM");
  }

  @Test
  void atMostOneMessageAnHour() {
    alert.check();
    now = now.plus(Duration.ofMinutes(59));
    alert.check();
    assertThat(channel.sent).hasSize(1);

    now = now.plus(Duration.ofMinutes(1));
    alert.check();
    assertThat(channel.sent).hasSize(2);
  }

  @Test
  void quietWhenTheAutopilotWasStopped() {
    when(keepAwake.autopilotOn()).thenReturn(false);

    alert.check();

    assertThat(channel.sent).isEmpty();
    verify(monitor).reported(SLEEP);
  }

  @Test
  void triedAgainWhenTheNetworkIsNotBackYet() {
    channel.failures.add(new AlertDeliveryException("Telegram unreachable", true));
    alert.run();
    assertThat(channel.sent).isEmpty();
    verify(monitor, never()).reported(SLEEP);

    alert.run();
    assertThat(channel.sent).hasSize(1);
  }
}
