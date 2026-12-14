package ai.tradepilot.risk.discipline;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.marketdata.health.FeedHealthState;
import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.risk.sleep.InMemorySleepModeRepository;
import ai.tradepilot.risk.sleep.SleepMode;
import ai.tradepilot.risk.sleep.SleepProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;

/**
 * Shared set-up for discipline tests: one account at 11:30 IST (06:00 UTC) on 8 Dec 2026, so the
 * last reset was 18:30 UTC the day before and the next is 18:30 UTC today.
 */
abstract class DisciplineFixture {

  static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  static final Instant NOW = Instant.parse("2026-12-08T06:00:00Z");
  static final Instant LAST_RESET = Instant.parse("2026-12-07T18:30:00Z");
  static final Instant NEXT_RESET = Instant.parse("2026-12-08T18:30:00Z");

  final InMemoryDisciplineRepository repository = new InMemoryDisciplineRepository();
  final FakeLedger ledger = new FakeLedger();
  final EventCalendar calendar = mock(EventCalendar.class);
  final LatencyWatchdog watchdog = mock(LatencyWatchdog.class);
  final MovableClock clock = new MovableClock(NOW);
  final Map<UUID, String> syncProblems = new HashMap<>();
  final InMemorySleepModeRepository sleepRepository = new InMemorySleepModeRepository();
  DisciplineEngine engine;

  @BeforeEach
  void setUpFixture() {
    when(watchdog.health()).thenReturn(healthy());
    when(watchdog.lastTickAge(any())).thenReturn(Duration.ofMillis(200));
    when(calendar.highImpactBetween(any(), any())).thenReturn(List.of());
    engine =
        new DisciplineEngine(
            repository,
            ledger,
            calendar,
            watchdog,
            user -> Optional.ofNullable(syncProblems.get(user)),
            new SleepMode(sleepRepository, SleepProperties.defaults(), clock),
            DisciplineProperties.defaults(),
            clock);
  }

  /** A healthy feed snapshot. */
  static FeedHealth healthy() {
    return new FeedHealth(FeedHealthState.HEALTHY, null, NOW, 150L, Map.of("BTCUSD", 200L), null);
  }

  /** A high-impact event at the given time. */
  static EconomicEvent highImpact(String title, Instant at) {
    return new EconomicEvent(1L, title, at, EventImpact.HIGH, "MANUAL", null, NOW);
  }

  /** A clock the test moves by hand. */
  static final class MovableClock extends Clock {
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
