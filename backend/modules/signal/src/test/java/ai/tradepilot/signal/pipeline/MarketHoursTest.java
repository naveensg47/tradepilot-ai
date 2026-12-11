package ai.tradepilot.signal.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.pipeline.MarketHoursSettings.WeeklyClosure;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** Unit tests for the gold weekend pause (ADR-0029). */
class MarketHoursTest {

  private final MarketHours hours =
      new MarketHours(
          new MarketHoursSettings(
              Map.of(
                  "XAUTUSD",
                  new WeeklyClosure(
                      ZoneId.of("America/New_York"),
                      DayOfWeek.FRIDAY,
                      LocalTime.of(17, 0),
                      DayOfWeek.SUNDAY,
                      LocalTime.of(18, 0)))));

  @Test
  void goldIsClosedFromFridayEveningToSundayEveningNewYorkTime() {
    // Friday 11 Dec 2026, 22:00 UTC = 17:00 New York (EST): closed.
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-12-11T22:00:00Z"))).isPresent();
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-12-12T12:00:00Z"))).isPresent();
    // Sunday 13 Dec, 22:59 UTC = 17:59 New York: still closed; 23:00 UTC opens.
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-12-13T22:59:00Z"))).isPresent();
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-12-13T23:00:00Z"))).isEmpty();
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-12-11T21:59:00Z"))).isEmpty();
  }

  @Test
  void daylightSavingMovesTheUtcTimes() {
    // Friday 10 Jul 2026, 21:00 UTC = 17:00 New York (EDT): closed.
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-07-10T21:00:00Z"))).isPresent();
    assertThat(hours.closedReason("XAUTUSD", Instant.parse("2026-07-10T20:59:00Z"))).isEmpty();
  }

  @Test
  void instrumentsWithoutAClosureNeverClose() {
    assertThat(hours.closedReason("BTCUSD", Instant.parse("2026-12-12T12:00:00Z"))).isEmpty();
  }

  @Test
  void theWeekendPausePausesEveryInstrumentUntilSwitchedOff() {
    AtomicBoolean stored = new AtomicBoolean(true);
    WeekendPauseRepository repo =
        new WeekendPauseRepository() {
          @Override
          public Optional<Boolean> find() {
            return Optional.of(stored.get());
          }

          @Override
          public void save(boolean enabled, Instant at) {
            stored.set(enabled);
          }
        };
    WeekendPause pause =
        new WeekendPause(new WeekendPauseSettings(true, null), repo, Clock.systemUTC());
    MarketHours withPause = new MarketHours(new MarketHoursSettings(Map.of()), pause);
    Instant saturday = Instant.parse("2026-12-12T12:00:00Z");

    assertThat(withPause.closedReason("BTCUSD", saturday))
        .hasValueSatisfying(r -> assertThat(r).startsWith("Weekend pause: no new trades until"));
    assertThat(withPause.closedReason("BTCUSD", Instant.parse("2026-12-11T12:00:00Z"))).isEmpty();

    pause.set(false);
    assertThat(withPause.closedReason("BTCUSD", saturday)).isEmpty();
    assertThat(stored.get()).isFalse();
  }
}
