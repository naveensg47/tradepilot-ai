package ai.tradepilot.signal.openingbell;

import static ai.tradepilot.signal.openingbell.OpeningBellFixture.LONDON_OPEN;
import static ai.tradepilot.signal.openingbell.OpeningBellFixture.m5;
import static ai.tradepilot.signal.openingbell.OpeningBellFixture.range;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The opening bell over stored candles: when it looks, what it finds, and the page's view. */
class OpeningBellTest {

  private final CandleRepository repository = mock(CandleRepository.class);
  private final List<Candle> stored = new ArrayList<>(range());

  @BeforeEach
  void setUp() {
    when(repository.findLatest(eq("XAUTUSD"), eq(Timeframe.M5), any(), anyInt()))
        .thenAnswer(inv -> {
          Instant before = inv.getArgument(2);
          return stored.stream().filter(c -> c.openTime().isBefore(before)).toList();
        });
  }

  private OpeningBell bell(Instant now) {
    return new OpeningBell(
        OpeningBellSettings.defaults(), repository, Clock.fixed(now, ZoneOffset.UTC));
  }

  @Test
  void findsTheBreakoutAtTheCloseThatMadeIt() {
    stored.add(m5(3, "2659", "2664", "2658", "2663"));
    Instant close = LONDON_OPEN.plus(Duration.ofMinutes(20));

    assertThat(bell(close).at("XAUTUSD", close))
        .get()
        .satisfies(b -> assertThat(b.kind()).isEqualTo(OpeningBellKind.BREAKOUT));
    assertThat(bell(close).describe("XAUTUSD", close))
        .contains("Opening bell (London open, 08:00 UTC)")
        .contains("high 2660, low 2650 (10 points)")
        .contains("buy at the close 2663, stop 2655, TP1 2670, TP2 2680")
        .contains("OPENING_BREAKOUT");
  }

  @Test
  void looksOnlyInsideTheWindowOnWeekdaysForWatchedInstruments() {
    Instant rangeEnd = LONDON_OPEN.plus(Duration.ofMinutes(15));
    assertThat(bell(rangeEnd).at("XAUTUSD", rangeEnd)).as("range still forming").isEmpty();
    Instant late = LONDON_OPEN.plus(Duration.ofMinutes(50));
    stored.add(m5(9, "2659", "2664", "2658", "2663"));
    assertThat(bell(late).at("XAUTUSD", late)).as("after the window").isEmpty();
    Instant saturday = Instant.parse("2026-12-19T08:20:00Z");
    assertThat(bell(saturday).at("XAUTUSD", saturday)).isEmpty();
    assertThat(bell(rangeEnd).at("ETHUSD", rangeEnd)).isEmpty();
  }

  @Test
  void aMissingRangeCandleMeansNoSetup() {
    stored.remove(1);
    stored.add(m5(3, "2659", "2664", "2658", "2663"));
    Instant close = LONDON_OPEN.plus(Duration.ofMinutes(20));

    assertThat(bell(close).at("XAUTUSD", close)).isEmpty();
  }

  @Test
  void theCardShowsEachOpenWithItsRangeAndSetups() {
    stored.add(m5(3, "2659", "2664", "2658", "2663"));
    Instant now = LONDON_OPEN.plus(Duration.ofMinutes(22));

    List<OpeningBell.OpenStatus> rows = bell(now).today("XAUTUSD");

    assertThat(rows).hasSize(2);
    OpeningBell.OpenStatus london = rows.getFirst();
    assertThat(london.session()).isEqualTo("London open");
    assertThat(london.phase()).isEqualTo(OpeningBell.Phase.WATCHING);
    assertThat(london.rangeHigh()).isEqualByComparingTo("2660");
    assertThat(london.setups())
        .singleElement()
        .extracting(OpeningBellSetup::headline)
        .isEqualTo("Breakout up");
    OpeningBell.OpenStatus newYork = rows.get(1);
    assertThat(newYork.phase()).isEqualTo(OpeningBell.Phase.WAITING);
    // 09:30 in New York is 14:30 UTC in December.
    assertThat(newYork.opensAt()).isEqualTo(Instant.parse("2026-12-16T14:30:00Z"));
  }
}
