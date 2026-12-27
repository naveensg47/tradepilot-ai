package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.awake.ComputerSleep;
import ai.tradepilot.execution.awake.SleepMonitor;
import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.marketdata.health.FeedHealthState;
import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link OutageWatcher}: quiet blips, one alert per outage, back to normal. */
class OutageWatcherTest {

  private static final UUID USER = UUID.randomUUID();

  private final FakeChannel channel = new FakeChannel();
  private final AtomicReference<String> deltaProblem = new AtomicReference<>();
  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-14T10:00:00Z"));
  private final LatencyWatchdog watchdog = mock(LatencyWatchdog.class);
  private final SleepMonitor sleep = mock(SleepMonitor.class);
  private boolean asleep;
  private final QuietHours quiet = new QuietHours(() -> asleep);
  private OutageWatcher watcher;

  @BeforeEach
  void setUp() {
    TradingAccountService accounts = mock(TradingAccountService.class);
    when(accounts.exchangeAccount()).thenReturn(Optional.of(USER));
    when(watchdog.health()).thenReturn(health(true));
    ExchangeSyncStatus sync = user -> Optional.ofNullable(deltaProblem.get());
    AlertService alerts =
        new AlertService(
            channel, new InMemoryAlertPreferences(), TestSettings.settings(), quiet, clock);
    watcher =
        new OutageWatcher(
            sync, accounts, watchdog, alerts, TestSettings.settings(), quiet, sleep, clock);
  }

  @Test
  void aShortBlipStaysQuiet() {
    deltaProblem.set("The app cannot reach Delta to check your trades.");
    watcher.check();
    clock.advance(Duration.ofSeconds(30));
    watcher.check();
    deltaProblem.set(null);
    watcher.check();

    assertThat(channel.sent).isEmpty();
  }

  @Test
  void inSleepModeOnlyAProblemOfFiveMinutesWakesTheTrader() {
    asleep = true;
    deltaProblem.set("The app cannot reach Delta to check your trades.");
    watcher.check();
    clock.advance(Duration.ofMinutes(4));
    watcher.check();
    assertThat(channel.sent).isEmpty();

    clock.advance(Duration.ofMinutes(1));
    watcher.check();

    assertThat(channel.sent).hasSize(1);
    assertThat(channel.sent.getFirst()).contains("New trades paused", "/panic");
  }

  /** ADR-0155: never says trades keep their stop when a missing stop is the problem. */
  @Test
  void aMissingStopIsNotCalledSafe() {
    deltaProblem.set("Your BTCUSD trade has no stop-loss on Delta.");
    watcher.check();
    clock.advance(Duration.ofSeconds(61));
    watcher.check();

    assertThat(channel.sent.getFirst())
        .contains("no stop-loss on Delta")
        .doesNotContain("keep their stop-loss");
  }

  @Test
  void aLastingOutageIsReportedOnceAndItsEndToo() {
    deltaProblem.set("The app cannot reach Delta to check your trades.");
    watcher.check();
    clock.advance(Duration.ofSeconds(61));
    watcher.check();
    clock.advance(Duration.ofMinutes(4));
    watcher.check();
    deltaProblem.set(null);
    watcher.check();

    assertThat(channel.sent).hasSize(2);
    assertThat(channel.sent.get(0))
        .startsWith("⚠️ New trades paused: The app cannot reach Delta")
        .contains("keep their stop-loss");
    assertThat(channel.sent.get(1))
        .isEqualTo("✅ Back to normal: the Delta connection problem cleared after about 5 minutes.");
  }

  @Test
  void stoppedPricesAreReportedToo() {
    when(watchdog.health()).thenReturn(health(false));
    watcher.check();
    clock.advance(Duration.ofSeconds(60));
    watcher.check();

    assertThat(channel.sent).singleElement().asString().contains("Prices lag");
  }

  @Test
  void timeTheComputerSleptDoesNotCount() {
    when(watchdog.health()).thenReturn(health(false));
    Instant fellAsleep = clock.instant();
    watcher.check();
    clock.advance(Duration.ofMinutes(15));
    when(sleep.lastSleep())
        .thenReturn(
            Optional.of(new ComputerSleep(fellAsleep, clock.instant(), Duration.ofMinutes(15))));
    watcher.check();
    assertThat(channel.sent).isEmpty();

    clock.advance(Duration.ofSeconds(60));
    watcher.check();

    assertThat(channel.sent).hasSize(1);
  }

  @Test
  void aFailedSendIsTriedAgainAtTheNextCheck() {
    deltaProblem.set("Delta shows a position the app did not open.");
    watcher.check();
    clock.advance(Duration.ofSeconds(61));
    channel.failures.add(new AlertDeliveryException("Telegram unreachable", true));
    watcher.check();
    watcher.check();

    assertThat(channel.sent).singleElement().asString().contains("position the app did not open");
  }

  private static FeedHealth health(boolean healthy) {
    return new FeedHealth(
        healthy ? FeedHealthState.HEALTHY : FeedHealthState.PAUSED,
        healthy ? null : "Prices lag by more than 2 s.",
        Instant.parse("2026-12-14T09:00:00Z"),
        null,
        Map.of(),
        null);
  }

  /** A clock the test moves by hand. */
  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant start) {
      this.now = start;
    }

    void advance(Duration by) {
      now = now.plus(by);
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
