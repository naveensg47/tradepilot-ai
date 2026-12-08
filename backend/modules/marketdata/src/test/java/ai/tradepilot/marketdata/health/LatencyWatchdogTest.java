package ai.tradepilot.marketdata.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Tests the latency watchdog's trips and its 30-second recovery (ADR-0020). */
class LatencyWatchdogTest {

  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final TestClock clock = new TestClock(Instant.parse("2026-12-08T10:00:00Z"));
  private LatencyWatchdog watchdog;

  @BeforeEach
  void setUp() {
    watchdog =
        new LatencyWatchdog(
            FeedHealthSettings.defaults(), events, new SimpleMeterRegistry(), clock);
  }

  @Test
  void startsPausedUntilPricesHaveBeenHealthyForThirtySeconds() {
    assertThat(watchdog.health().healthy()).isFalse();

    for (int s = 0; s < 31; s++) {
      tick("BTCUSD", 120);
      clock.advance(Duration.ofSeconds(1));
      watchdog.evaluate();
    }

    assertThat(watchdog.health().healthy()).isTrue();
    verify(events, times(1)).publishEvent(any(FeedHealthChangedEvent.class));
  }

  @Test
  void lagAboveOneSecondPausesAndNeedsThirtyHealthySecondsToResume() {
    becomeHealthy();

    for (int i = 0; i < 20; i++) {
      tick("BTCUSD", 1500);
    }
    watchdog.evaluate();

    assertThat(watchdog.health().healthy()).isFalse();
    assertThat(watchdog.health().reason()).contains("ms late");

    // Lag back to normal: the slow samples leave the 10 s window, then 30 s of health is needed.
    for (int s = 0; s < 15; s++) {
      clock.advance(Duration.ofSeconds(1));
      tick("BTCUSD", 100);
      watchdog.evaluate();
    }
    assertThat(watchdog.health().healthy()).isFalse();
    assertThat(watchdog.health().resumesAt()).isNotNull();

    for (int s = 0; s < 30; s++) {
      clock.advance(Duration.ofSeconds(1));
      tick("BTCUSD", 100);
      watchdog.evaluate();
    }
    assertThat(watchdog.health().healthy()).isTrue();
  }

  @Test
  void silenceForFiveSecondsPauses() {
    becomeHealthy();

    clock.advance(Duration.ofSeconds(6));
    watchdog.evaluate();

    assertThat(watchdog.health().healthy()).isFalse();
    assertThat(watchdog.health().reason()).contains("No live prices");
    assertThat(watchdog.lastTickAge("BTCUSD")).isGreaterThan(Duration.ofSeconds(5));
  }

  @Test
  void clockAheadOfTheExchangePauses() {
    becomeHealthy();

    tick("BTCUSD", -900);
    watchdog.evaluate();

    assertThat(watchdog.health().reason()).contains("clock");
  }

  @Test
  void threeSlowOrderAcksInAnHourPause() {
    becomeHealthy();

    watchdog.recordOrderAck(Duration.ofSeconds(4));
    watchdog.recordOrderAck(Duration.ofSeconds(5));
    watchdog.recordOrderAck(Duration.ofMillis(200));
    tick("BTCUSD", 100);
    watchdog.evaluate();
    assertThat(watchdog.health().healthy()).isTrue();

    watchdog.recordOrderAck(Duration.ofSeconds(4));
    watchdog.evaluate();
    assertThat(watchdog.health().healthy()).isFalse();
  }

  @Test
  void percentileUsesNearestRank() {
    long[] values = new long[100];
    for (int i = 0; i < 100; i++) {
      values[i] = i + 1;
    }
    assertThat(LatencyWatchdog.percentile95(values)).isEqualTo(95);
    assertThat(LatencyWatchdog.percentile95(new long[] {7})).isEqualTo(7);
  }

  @Test
  void unchangedStateIsNotRepublished() {
    watchdog.evaluate();
    watchdog.evaluate();
    verify(events, never()).publishEvent(any(FeedHealthChangedEvent.class));
  }

  /** Feeds 31 seconds of healthy prices. */
  private void becomeHealthy() {
    for (int s = 0; s < 31; s++) {
      tick("BTCUSD", 100);
      clock.advance(Duration.ofSeconds(1));
      watchdog.evaluate();
    }
    tick("BTCUSD", 100);
    assertThat(watchdog.health().healthy()).isTrue();
  }

  /** Delivers one price stamped {@code lagMs} before now. */
  private void tick(String symbol, long lagMs) {
    watchdog.onTicker(
        new TickerUpdatedEvent(
            new Ticker(
                symbol,
                BigDecimal.ONE,
                BigDecimal.ONE,
                null,
                null,
                BigDecimal.ONE,
                clock.instant().minusMillis(lagMs))));
  }

  /** A clock the test moves forward by hand. */
  static final class TestClock extends Clock {
    private Instant now;

    TestClock(Instant start) {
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
