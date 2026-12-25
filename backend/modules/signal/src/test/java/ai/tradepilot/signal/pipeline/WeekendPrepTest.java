package ai.tradepilot.signal.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.risk.quiet.HolidayMode;
import ai.tradepilot.risk.quiet.QuietMarketRepository;
import ai.tradepilot.risk.quiet.QuietMarketSettings;
import ai.tradepilot.risk.quiet.QuietMarkets;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** When gold's weekend starts and ends, holidays included, and what it blocks (ADR-0120). */
class WeekendPrepTest {

  private static final MarketHoursSettings GOLD =
      new MarketHoursSettings(Map.of("XAUTUSD", new WeekendPauseSettings(true, null).window()));

  private final QuietMarketRepository repository = mock(QuietMarketRepository.class);
  private QuietMarkets quiet;
  private WeekendPrep prep;
  private MarketHours hours;

  @BeforeEach
  void setUp() {
    when(repository.find()).thenReturn(Optional.empty());
    quiet = new QuietMarkets(repository, Clock.systemUTC());
    prep = new WeekendPrep(GOLD, quiet, WeekendPrepSettings.defaults());
    hours = new MarketHours(GOLD, null, prep, quiet);
  }

  @Test
  void anOrdinaryWeekendRunsFromFridayToSundayEvening() {
    assertThat(prep.weekend("XAUTUSD", at("2026-12-16T12:00:00Z")))
        .contains(weekend("2026-12-18T22:00:00Z", "2026-12-20T23:00:00Z"));
    // Still the same weekend on the Saturday; the next one once it is open again.
    assertThat(prep.weekend("XAUTUSD", at("2026-12-19T12:00:00Z")))
        .contains(weekend("2026-12-18T22:00:00Z", "2026-12-20T23:00:00Z"));
  }

  @Test
  void christmas2026ClosesOnThursdayAt1345NewYorkTime() {
    assertThat(prep.weekend("XAUTUSD", at("2026-12-22T12:00:00Z")))
        .contains(weekend("2026-12-24T18:45:00Z", "2026-12-27T23:00:00Z"));
  }

  @Test
  void newYear2027ClosesOnThursdayAtTheUsualTime() {
    assertThat(prep.weekend("XAUTUSD", at("2026-12-29T12:00:00Z")))
        .contains(weekend("2026-12-31T22:00:00Z", "2027-01-03T23:00:00Z"));
  }

  @Test
  void aChristmasMondayKeepsTheMarketShutUntilMondayEvening() {
    // Christmas 2033 is a Sunday, so gold is shut on Monday the 26th.
    assertThat(prep.weekend("XAUTUSD", at("2033-12-26T12:00:00Z")))
        .contains(weekend("2033-12-23T22:00:00Z", "2033-12-26T23:00:00Z"));
  }

  @Test
  void preparesOnlyInTheLastHourBeforeTheClose() {
    assertThat(prep.preparing("XAUTUSD", at("2026-12-18T20:59:59Z"))).isEmpty();
    assertThat(prep.preparing("XAUTUSD", at("2026-12-18T21:00:00Z"))).isPresent();
    assertThat(prep.preparing("XAUTUSD", at("2026-12-18T22:00:00Z"))).isEmpty();
  }

  @Test
  void bitcoinHasNoWeekendGap() {
    assertThat(prep.weekend("BTCUSD", at("2026-12-18T21:30:00Z"))).isEmpty();
    assertThat(prep.preparing("BTCUSD", at("2026-12-18T21:30:00Z"))).isEmpty();
    assertThat(hours.closedReason("BTCUSD", at("2026-12-18T21:30:00Z"))).isEmpty();
  }

  @Test
  void noNewGoldTradeWhileGettingReadyOrOverALongWeekend() {
    assertThat(hours.closedReason("XAUTUSD", at("2026-12-18T21:30:00Z")))
        .hasValueSatisfying(why -> assertThat(why).contains("Getting ready for the weekend"));
    assertThat(hours.closedReason("XAUTUSD", at("2026-12-24T19:00:00Z")))
        .hasValueSatisfying(
            why -> assertThat(why).contains("long weekend", "Sun 27 Dec 18:00 (America/New_York)"));
  }

  @Test
  void switchedOffNothingIsPreparedAndTheLastHourTradesAsBefore() {
    quiet.change(new QuietMarketSettings(HolidayMode.AUTO, false, true));

    assertThat(prep.preparing("XAUTUSD", at("2026-12-18T21:30:00Z"))).isEmpty();
    assertThat(hours.closedReason("XAUTUSD", at("2026-12-18T21:30:00Z"))).isEmpty();
  }

  @Test
  void theHolidayGuardPausesEveryMarketOnChristmasDayButNotOnChristmasEve() {
    assertThat(hours.closedReason("BTCUSD", at("2026-12-24T12:00:00Z"))).isEmpty();
    assertThat(hours.closedReason("BTCUSD", at("2026-12-25T12:00:00Z")))
        .hasValueSatisfying(
            why -> assertThat(why).contains("Holiday guard", "Christmas Day", "Fri 25 Dec 17:00"));

    quiet.change(new QuietMarketSettings(HolidayMode.HALF_SIZE, true, true));
    assertThat(hours.closedReason("BTCUSD", at("2026-12-25T12:00:00Z"))).isEmpty();
  }

  @Test
  void aHolidayThatRunsIntoTheWeekendIsOneClosure() {
    WeekendPauseRepository on = mock(WeekendPauseRepository.class);
    when(on.find()).thenReturn(Optional.of(true));
    WeekendPause pause =
        new WeekendPause(new WeekendPauseSettings(true, null), on, Clock.systemUTC());
    MarketHours all = new MarketHours(GOLD, pause, prep, quiet);

    // Christmas Day 2026 is a Friday: both markets open again on Sunday 18:00 New York.
    for (String symbol : new String[] {"BTCUSD", "XAUTUSD"}) {
      assertThat(all.closure(symbol, at("2026-12-25T17:58:00Z")))
          .hasValueSatisfying(c -> {
            assertThat(c.symbol()).isEqualTo(symbol);
            assertThat(c.holiday()).isEqualTo("Christmas Day");
            assertThat(c.reopensAt()).isEqualTo(at("2026-12-27T23:00:00Z"));
          });
    }
    assertThat(all.closure("BTCUSD", at("2026-12-26T12:00:00Z")))
        .hasValueSatisfying(c -> assertThat(c.holiday()).isNull());
    assertThat(all.closure("BTCUSD", at("2026-12-27T23:00:00Z"))).isEmpty();
    // Without the weekend pause Bitcoin is back as soon as the holiday ends.
    assertThat(hours.closure("BTCUSD", at("2026-12-25T17:58:00Z")))
        .hasValueSatisfying(c -> assertThat(c.reopensAt()).isEqualTo(at("2026-12-25T22:00:00Z")));
  }

  private static Instant at(String iso) {
    return Instant.parse(iso);
  }

  private static WeekendPrep.Weekend weekend(String close, String reopen) {
    return new WeekendPrep.Weekend(at(close), at(reopen));
  }
}
