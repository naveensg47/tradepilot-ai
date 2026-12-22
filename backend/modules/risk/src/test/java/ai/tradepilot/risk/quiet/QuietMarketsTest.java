package ai.tradepilot.risk.quiet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The holiday guard and its switches (ADR-0119). */
class QuietMarketsTest {

  private static final Instant EVE = Instant.parse("2026-12-24T12:00:00Z");
  private static final Instant CHRISTMAS = Instant.parse("2026-12-25T12:00:00Z");

  private final Clock clock = Clock.fixed(EVE, ZoneOffset.UTC);
  private final InMemoryQuietMarketRepository repository = new InMemoryQuietMarketRepository();
  private final QuietMarkets quiet = new QuietMarkets(repository, clock);

  @Test
  void automaticPausesOnChristmasDayAndHalvesTheSizeOnChristmasEve() {
    assertThat(quiet.holidayAt(EVE))
        .hasValueSatisfying(h -> {
          assertThat(h.name()).isEqualTo("Christmas Eve");
          assertThat(h.halfSize()).isTrue();
          assertThat(h.endsAt()).isEqualTo("2026-12-24T22:00:00Z");
        });
    assertThat(quiet.holidayAt(CHRISTMAS)).hasValueSatisfying(h -> assertThat(h.pauses()).isTrue());
    assertThat(quiet.holidayAt(Instant.parse("2026-12-22T12:00:00Z"))).isEmpty();
  }

  @Test
  void theTradersChoiceAppliesAtOnceAndIsStored() {
    quiet.change(new QuietMarketSettings(HolidayMode.HALF_SIZE, true, true));
    assertThat(quiet.holidayAt(CHRISTMAS))
        .hasValueSatisfying(h -> assertThat(h.halfSize()).isTrue());

    quiet.change(new QuietMarketSettings(HolidayMode.PAUSE, true, true));
    assertThat(quiet.holidayAt(EVE)).hasValueSatisfying(h -> assertThat(h.pauses()).isTrue());

    quiet.change(new QuietMarketSettings(HolidayMode.OFF, false, true));
    assertThat(quiet.holidayAt(CHRISTMAS)).isEmpty();
    assertThat(quiet.upcoming(EVE, 3)).isEmpty();
    assertThat(new QuietMarkets(repository, clock).settings().weekendPrep()).isFalse();
  }

  @Test
  void listsTheNextHolidaysWithoutTheRunningOne() {
    assertThat(quiet.upcoming(EVE, 4))
        .extracting(HolidayStatus::name)
        .containsExactly(
            "Christmas Day", "the day after Christmas", "New Year's Eve", "New Year's Day");
  }

  @Test
  void anUnreadableDatabaseKeepsTheCarefulDefaults() {
    QuietMarketRepository broken = mock(QuietMarketRepository.class);
    when(broken.find()).thenThrow(new IllegalStateException("down"));

    assertThat(new QuietMarkets(broken, clock).settings())
        .isEqualTo(QuietMarketSettings.defaults());
  }
}
