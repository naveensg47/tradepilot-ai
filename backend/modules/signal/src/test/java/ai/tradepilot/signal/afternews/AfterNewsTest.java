package ai.tradepilot.signal.afternews;

import static ai.tradepilot.signal.afternews.AfterNewsFixture.RELEASE;
import static ai.tradepilot.signal.afternews.AfterNewsFixture.before;
import static ai.tradepilot.signal.afternews.AfterNewsFixture.m5;
import static ai.tradepilot.signal.afternews.AfterNewsFixture.spike;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The after-the-news setup over the calendar and stored candles, and the page's view. */
class AfterNewsTest {

  private final CandleRepository repository = mock(CandleRepository.class);
  private final EventCalendar calendar = mock(EventCalendar.class);
  private final List<Candle> stored = new ArrayList<>(before());
  private final EconomicEvent cpi =
      new EconomicEvent(1L, "US CPI", RELEASE, EventImpact.HIGH, "FEED", null, RELEASE);

  @BeforeEach
  void setUp() {
    stored.add(spike());
    when(repository.findLatest(eq("XAUTUSD"), eq(Timeframe.M5), any(), anyInt()))
        .thenAnswer(inv -> {
          Instant upTo = inv.getArgument(2);
          return stored.stream().filter(c -> c.openTime().isBefore(upTo)).toList();
        });
    when(calendar.highImpactBetween(any(), any()))
        .thenAnswer(inv -> {
          Instant from = inv.getArgument(0);
          Instant to = inv.getArgument(1);
          return RELEASE.isBefore(from) || RELEASE.isAfter(to) ? List.of() : List.of(cpi);
        });
  }

  private AfterNews afterNews(Instant now) {
    return new AfterNews(
        AfterNewsSettings.defaults(), calendar, repository, Clock.fixed(now, ZoneOffset.UTC));
  }

  @Test
  void findsTheFollowThroughAtTheCloseThatMadeIt() {
    stored.add(m5(1, "2660", "2661", "2656", "2658"));
    stored.add(m5(2, "2658", "2666", "2657", "2665"));
    Instant close = RELEASE.plus(Duration.ofMinutes(15));

    assertThat(afterNews(close).at("XAUTUSD", close))
        .get()
        .satisfies(s -> assertThat(s.kind()).isEqualTo(AfterNewsKind.FOLLOW_THROUGH));
    assertThat(afterNews(close).describe("XAUTUSD", close))
        .contains("After the news (US CPI, released 13:30 UTC)")
        .contains("high 2662, low 2649 (13 points)")
        .contains("buy at the close 2665, stop 2654.7, TP1 2675.3, TP2 2685.6")
        .contains("NEWS_FOLLOW_THROUGH");
  }

  @Test
  void looksOnlyAfterTheSpikeInsideTheWindowForWatchedInstruments() {
    Instant spikeClose = RELEASE.plus(Duration.ofMinutes(5));
    assertThat(afterNews(spikeClose).at("XAUTUSD", spikeClose)).as("spike itself").isEmpty();
    stored.add(m5(13, "2660", "2668", "2659", "2667"));
    Instant late = RELEASE.plus(Duration.ofMinutes(70));
    assertThat(afterNews(late).at("XAUTUSD", late)).as("after the window").isEmpty();
    assertThat(afterNews(spikeClose).at("ETHUSD", spikeClose.plusSeconds(300))).isEmpty();
  }

  @Test
  void aQuietReleaseHasNothingToTrade() {
    stored.set(stored.size() - 1, m5(0, "2651", "2653", "2650.5", "2652"));
    stored.add(m5(1, "2652", "2660", "2652", "2659"));
    Instant close = RELEASE.plus(Duration.ofMinutes(10));

    assertThat(afterNews(close).at("XAUTUSD", close)).isEmpty();
    assertThat(afterNews(close).today("XAUTUSD"))
        .singleElement()
        .satisfies(r -> assertThat(r.moved()).isFalse());
  }

  @Test
  void aCalendarFailureMeansNoSetupAndNoCrash() {
    doThrow(new IllegalStateException("down")).when(calendar).highImpactBetween(any(), any());
    Instant close = RELEASE.plus(Duration.ofMinutes(15));

    assertThat(afterNews(close).at("XAUTUSD", close)).isEmpty();
    assertThat(afterNews(close).today("XAUTUSD")).isEmpty();
  }

  @Test
  void thePageShowsEachPhaseAndTheSetupsFound() {
    assertThat(afterNews(RELEASE.minus(Duration.ofHours(2))).today("XAUTUSD"))
        .singleElement()
        .satisfies(r -> assertThat(r.phase()).isEqualTo(AfterNews.Phase.WAITING));
    assertThat(afterNews(RELEASE.plusSeconds(60)).today("XAUTUSD"))
        .singleElement()
        .satisfies(r -> assertThat(r.phase()).isEqualTo(AfterNews.Phase.SPIKE));

    stored.add(m5(1, "2660", "2661", "2656", "2658"));
    stored.add(m5(2, "2658", "2666", "2657", "2665"));
    List<AfterNews.ReleaseStatus> rows =
        afterNews(RELEASE.plus(Duration.ofMinutes(17))).today("XAUTUSD");

    assertThat(rows)
        .singleElement()
        .satisfies(r -> {
          assertThat(r.phase()).isEqualTo(AfterNews.Phase.WATCHING);
          assertThat(r.spikeHigh()).isEqualByComparingTo("2662");
          assertThat(r.moved()).isTrue();
          assertThat(r.setups()).hasSize(1);
        });
  }
}
