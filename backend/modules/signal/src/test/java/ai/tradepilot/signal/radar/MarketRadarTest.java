package ai.tradepilot.signal.radar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.priceaction.CandleSignal;
import ai.tradepilot.analysis.priceaction.MarketStructure;
import ai.tradepilot.analysis.priceaction.PriceActionRead;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.analysis.priceaction.PriceActionSetupKind;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleFeed;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests {@link MarketRadar}: both instruments and sides, de-duplication, missing context (R15). */
class MarketRadarTest {

  /** 09:07:30Z: minute 09:07 and 5m bar 09:05 are still forming. */
  private static final Instant NOW = Instant.parse("2026-12-17T09:07:30Z");

  private final CandleFeed feed = mock(CandleFeed.class);
  private final PriceActionReader reader = mock(PriceActionReader.class);
  private final RadarSettings settings =
      new RadarSettings(
          true,
          List.of("XAUTUSD", "BTCUSD"),
          Duration.ofHours(4),
          Duration.ofHours(10),
          Duration.ofSeconds(30));
  private final MarketRadar radar =
      new MarketRadar(feed, reader, settings, Clock.fixed(NOW, ZoneOffset.UTC));

  /** Every candle of one size from {@code from} up to and including the forming one. */
  private static List<Candle> series(String symbol, Timeframe tf, Instant from, Instant now) {
    List<Candle> out = new ArrayList<>();
    for (Instant t = tf.floor(from); !t.isAfter(now); t = t.plus(tf.duration())) {
      if (t.isBefore(from)) {
        continue;
      }
      out.add(
          new Candle(
              symbol,
              tf,
              t,
              BigDecimal.TEN,
              BigDecimal.valueOf(11),
              BigDecimal.valueOf(9),
              BigDecimal.TEN,
              BigDecimal.ONE));
    }
    return out;
  }

  /** A read with one setup, or none. */
  private static PriceActionRead read(Direction direction, PriceActionSetupKind kind, double stop) {
    Optional<PriceActionSetup> setup =
        direction == null
            ? Optional.empty()
            : Optional.of(new PriceActionSetup(direction, kind, stop, 0, false, kind + " seen"));
    return new PriceActionRead(
        MarketStructure.unknown(), CandleSignal.NONE, List.of(), List.of(), 1, setup);
  }

  @BeforeEach
  void fullFeed() {
    when(feed.candles(any(), eq(Timeframe.M1), any(), any()))
        .thenAnswer(i -> series(i.getArgument(0), Timeframe.M1, i.getArgument(2), NOW));
    when(feed.candles(any(), eq(Timeframe.M5), any(), any()))
        .thenAnswer(i -> series(i.getArgument(0), Timeframe.M5, i.getArgument(2), NOW));
  }

  /** Makes the reader answer by the size of the bars it is handed. */
  private void readerSees(PriceActionRead m1, PriceActionRead m3, PriceActionRead m5) {
    when(reader.read(anyList()))
        .thenAnswer(i -> {
          List<Candle> bars = i.getArgument(0);
          return switch (bars.get(0).timeframe()) {
            case M1 -> m1;
            case M3 -> m3;
            case M5 -> m5;
            default -> throw new AssertionError("unexpected size");
          };
        });
  }

  @Test
  void readsBothInstrumentsOnAllThreeSizesWithNoFormingBar() {
    readerSees(read(null, null, 0), read(null, null, 0), read(null, null, 0));

    List<RadarReading> all = radar.readAll();

    assertThat(all).extracting(RadarReading::symbol).containsExactly("XAUTUSD", "BTCUSD");
    for (RadarReading r : all) {
      assertThat(r.frames()).extracting(RadarFrame::timeframe).containsExactly("1m", "3m", "5m");
      assertThat(r.frames()).allSatisfy(f -> assertThat(f.readable()).isTrue());
      assertThat(r.complete()).isTrue();
      assertThat(r.setups()).isEmpty();
    }
    verify(reader, times(6))
        .read(
            org.mockito.ArgumentMatchers.argThat(bars ->
                bars.stream().allMatch(c -> !c.closeTime().isAfter(NOW)) && !bars.isEmpty()));
  }

  @Test
  void sameSetupOnSeveralSizesIsListedOnceWithItsSizes() {
    readerSees(
        read(Direction.LONG, PriceActionSetupKind.LIQUIDITY_SWEEP, 100),
        read(Direction.LONG, PriceActionSetupKind.LIQUIDITY_SWEEP, 99),
        read(Direction.LONG, PriceActionSetupKind.LIQUIDITY_SWEEP, 98));

    RadarReading r = radar.reading("XAUTUSD");

    assertThat(r.setups()).hasSize(1);
    RadarSetup s = r.setups().get(0);
    assertThat(s.direction()).isEqualTo(Direction.LONG);
    assertThat(s.timeframes()).containsExactly("1m", "3m", "5m");
    assertThat(s.stop()).isEqualTo(98); // from the largest size
    assertThat(r.mixed()).isFalse();
  }

  @Test
  void shortsAreListedAndOppositeSidesAreFlaggedMixed() {
    readerSees(
        read(Direction.SHORT, PriceActionSetupKind.MOMENTUM_BREAK, 120),
        read(Direction.SHORT, PriceActionSetupKind.MOMENTUM_BREAK, 121),
        read(Direction.LONG, PriceActionSetupKind.TREND_CONTINUATION, 90));

    RadarReading r = radar.reading("BTCUSD");

    assertThat(r.setups())
        .extracting(RadarSetup::direction, RadarSetup::timeframes)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(Direction.SHORT, List.of("1m", "3m")),
            org.assertj.core.groups.Tuple.tuple(Direction.LONG, List.of("5m")));
    assertThat(r.mixed()).isTrue();
  }

  @Test
  void missingMinuteIsFlaggedOnOneAndThreeMinuteSizes() {
    Instant gap = Instant.parse("2026-12-17T08:31:00Z");
    when(feed.candles(any(), eq(Timeframe.M1), any(), any()))
        .thenAnswer(i ->
            series(i.getArgument(0), Timeframe.M1, i.getArgument(2), NOW).stream()
                .filter(c -> !c.openTime().equals(gap))
                .toList());
    readerSees(read(null, null, 0), read(null, null, 0), read(null, null, 0));

    RadarReading r = radar.reading("XAUTUSD");

    assertThat(r.complete()).isFalse();
    assertThat(r.frames().get(0).missing()).singleElement().asString().contains("1 1m candle");
    assertThat(r.frames().get(1).missing())
        .singleElement()
        .asString()
        .contains("1 3m bar(s) skipped")
        .contains("2026-12-17T08:30:00Z");
    assertThat(r.frames().get(2).missing()).isEmpty();
  }

  @Test
  void feedFailureIsFlaggedAndOtherSizesStillRead() {
    when(feed.candles(any(), eq(Timeframe.M1), any(), any()))
        .thenThrow(new IllegalStateException("down"));
    readerSees(read(null, null, 0), read(null, null, 0), read(null, null, 0));

    RadarReading r = radar.reading("XAUTUSD");

    assertThat(r.frames().get(0).readable()).isFalse();
    assertThat(r.frames().get(0).missing()).singleElement().asString().contains("Could not load");
    assertThat(r.frames().get(1).missing()).singleElement().asString().contains("1m candles");
    assertThat(r.frames().get(2).readable()).isTrue();
    assertThat(r.complete()).isFalse();
  }

  @Test
  void tooFewBarsIsFlaggedNotRead() {
    RadarSettings shortWindow =
        new RadarSettings(
            true, List.of("XAUTUSD"), Duration.ofMinutes(30), Duration.ofHours(10), Duration.ZERO);
    MarketRadar small =
        new MarketRadar(feed, reader, shortWindow, Clock.fixed(NOW, ZoneOffset.UTC));
    readerSees(read(null, null, 0), read(null, null, 0), read(null, null, 0));

    RadarReading r = small.reading("XAUTUSD");

    assertThat(r.frames().get(0).readable()).isFalse();
    assertThat(r.frames().get(0).missing()).anySatisfy(m -> assertThat(m).contains("are needed"));
    assertThat(r.frames().get(1).readable()).isFalse();
    assertThat(r.frames().get(2).readable()).isTrue();
  }

  @Test
  void servesTheCacheWhileFreshAndNothingWhenOff() {
    readerSees(read(null, null, 0), read(null, null, 0), read(null, null, 0));
    java.util.stream.IntStream.range(0, 16).parallel().forEach(i -> radar.reading("XAUTUSD"));
    verify(feed, times(1)).candles(eq("XAUTUSD"), eq(Timeframe.M5), any(), any());
    radar.reading("XAUTUSD");
    verify(feed, times(1)).candles(eq("XAUTUSD"), eq(Timeframe.M1), any(), any());

    MarketRadar off =
        new MarketRadar(
            feed,
            reader,
            new RadarSettings(
                false, List.of("BTCUSD"), Duration.ofHours(4), Duration.ofHours(10), Duration.ZERO),
            Clock.fixed(NOW, ZoneOffset.UTC));
    assertThat(off.readAll()).isEmpty();
    verify(feed, never()).candles(eq("BTCUSD"), any(), any(), any());
  }
}
