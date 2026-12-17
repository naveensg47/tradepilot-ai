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

  @Test
  void winterSummerAndOffsetGapBothMarketsBothDirections() {
    for (String utc :
        List.of(
            "2026-12-16T08:00:00Z",
            "2026-12-16T14:30:00Z",
            "2026-07-15T07:00:00Z",
            "2026-07-15T13:30:00Z",
            "2026-03-16T08:00:00Z",
            "2026-03-16T13:30:00Z",
            "2026-10-28T08:00:00Z",
            "2026-10-28T13:30:00Z")) {
      Instant open = Instant.parse(utc);
      Instant close = open.plusSeconds(1200);
      for (String symbol : List.of("BTCUSD", "XAUTUSD")) {
        when(repository.findLatest(eq(symbol), eq(Timeframe.M5), any(), anyInt()))
            .thenAnswer(i -> List.copyOf(stored));
        for (boolean up : List.of(true, false)) {
          stored.clear();
          List<Candle> bars = new ArrayList<>(range());
          bars.add(
              up ? m5(3, "2659", "2664", "2658", "2663") : m5(3, "2651", "2652", "2646", "2647"));
          for (Candle c : bars)
            stored.add(
                new Candle(
                    symbol,
                    Timeframe.M5,
                    open.plus(Duration.between(LONDON_OPEN, c.openTime())),
                    c.open(),
                    c.high(),
                    c.low(),
                    c.close(),
                    c.volume()));
          var setup = bell(close).at(symbol, close).orElseThrow();
          assertThat(setup.opensAt()).isEqualTo(open);
          assertThat(setup.headline()).isEqualTo(up ? "Breakout up" : "Breakout down");
          assertThat(setup.entry().compareTo(setup.stop())).isEqualTo(up ? 1 : -1);
          assertThat(setup.target1().compareTo(setup.entry())).isEqualTo(up ? 1 : -1);
          assertThat(setup.target2().compareTo(setup.target1())).isEqualTo(up ? 1 : -1);
          assertThat(bell(close).at(symbol, close)).contains(setup);
        }
      }
    }
  }

  @Test
  void fakeoutsAndExactBreakoutBufferOnBothSymbols() {
    for (String symbol : List.of("BTCUSD", "XAUTUSD")) {
      when(repository.findLatest(eq(symbol), eq(Timeframe.M5), any(), anyInt()))
          .thenAnswer(i -> List.copyOf(stored));
      var close = LONDON_OPEN.plusSeconds(1200);
      for (var bar :
          List.of(
              m5(3, "2651", "2661", "2650", "2661"),
              m5(3, "2661", "2662", "2655", "2656"),
              m5(3, "2649", "2655", "2648", "2654"))) {
        stored.clear();
        var bars = new ArrayList<>(range());
        bars.add(bar);
        for (var c : bars)
          stored.add(
              new Candle(
                  symbol,
                  Timeframe.M5,
                  c.openTime(),
                  c.open(),
                  c.high(),
                  c.low(),
                  c.close(),
                  c.volume()));
        var result = bell(close).at(symbol, close);
        if (bar.close().intValue() == 2661) {
          assertThat(result).isEmpty();
        } else {
          var setup = result.orElseThrow();
          assertThat(setup.kind()).isEqualTo(OpeningBellKind.FAKEOUT);
          int side = bar.close().intValue() == 2654 ? 1 : -1;
          assertThat(setup.direction().sign()).isEqualTo(side);
          assertThat(setup.entry().compareTo(setup.stop())).isEqualTo(side);
          assertThat(setup.target1().compareTo(setup.entry())).isEqualTo(side);
          assertThat(setup.target2().compareTo(setup.target1())).isEqualTo(side);
        }
      }
    }
  }

  @Test
  void configuredWeekdayAndOpenOverrideDefaults() {
    var custom =
        new OpeningBellSettings.Session(
            "Custom",
            ZoneOffset.UTC,
            java.time.LocalTime.of(8, 0),
            java.util.Set.of(java.time.DayOfWeek.WEDNESDAY));
    var settings =
        new OpeningBellSettings(
            true,
            List.of("XAUTUSD"),
            List.of(custom),
            15,
            30,
            new java.math.BigDecimal("0.1"),
            new java.math.BigDecimal("0.5"));
    stored.add(m5(3, "2659", "2664", "2658", "2663"));
    var close = LONDON_OPEN.plusSeconds(1200);
    var reader = new OpeningBell(settings, repository, Clock.fixed(close, ZoneOffset.UTC));
    assertThat(reader.at("XAUTUSD", close).orElseThrow().session()).isEqualTo("Custom");
    assertThat(reader.today("XAUTUSD")).hasSize(1);
    assertThat(reader.at("BTCUSD", close)).isEmpty();
    assertThat(
            new OpeningBell(
                    settings, repository, Clock.fixed(close.plusSeconds(86400), ZoneOffset.UTC))
                .today("XAUTUSD")
                .getFirst()
                .opensAt())
        .isEqualTo(LONDON_OPEN.plus(Duration.ofDays(7)));
  }

  /** IR-19: when the newest 5m bar is missing, the older breakout bar is not reported again. */
  @Test
  void aMissingNewestBarDoesNotRepeatTheLastSetup() {
    stored.add(m5(3, "2659", "2664", "2658", "2663"));
    Instant breakoutClose = LONDON_OPEN.plus(Duration.ofMinutes(20));
    OpeningBellSetup first = bell(breakoutClose).at("XAUTUSD", breakoutClose).orElseThrow();

    Instant nextClose = breakoutClose.plus(Duration.ofMinutes(5));
    assertThat(bell(nextClose).at("XAUTUSD", nextClose)).as("08:20 bar not stored").isEmpty();
    assertThat(bell(breakoutClose).at("XAUTUSD", breakoutClose))
        .as("asking again about the same close gives the same setup")
        .get()
        .extracting(OpeningBellSetup::key)
        .isEqualTo(first.key());
    assertThat(first.key()).isEqualTo("London open@2026-12-16T08:00:00Z:BREAKOUT:LONG");
  }

  /** IR-19: a gap inside the window means no trigger and no setups listed after it. */
  @Test
  void aGapInsideTheWindowIsUnknownNotASignal() {
    stored.add(m5(3, "2656", "2659", "2654", "2657"));
    // 08:20 missing; 08:25 would be a breakout, but what happened at 08:20 is unknown.
    stored.add(m5(5, "2659", "2664", "2658", "2663"));
    Instant close = LONDON_OPEN.plus(Duration.ofMinutes(30));

    assertThat(bell(close).at("XAUTUSD", close)).isEmpty();
    OpeningBell.OpenStatus london = bell(close.plusSeconds(60)).today("XAUTUSD").getFirst();
    assertThat(london.rangeHigh()).isEqualByComparingTo("2660");
    assertThat(london.setups()).isEmpty();
  }

  /** IR-19: the first window bar missing also counts as a gap. */
  @Test
  void contiguousCountsFromTheRangeEnd() {
    Instant rangeEnd = LONDON_OPEN.plus(Duration.ofMinutes(15));
    assertThat(OpeningBell.contiguous(List.of(m5(3, "1", "2", "1", "2")), rangeEnd)).isEqualTo(1);
    assertThat(OpeningBell.contiguous(List.of(m5(4, "1", "2", "1", "2")), rangeEnd)).isZero();
    assertThat(
            OpeningBell.contiguous(
                List.of(
                    m5(3, "1", "2", "1", "2"),
                    m5(4, "1", "2", "1", "2"),
                    m5(6, "1", "2", "1", "2")),
                rangeEnd))
        .isEqualTo(2);
  }
}
