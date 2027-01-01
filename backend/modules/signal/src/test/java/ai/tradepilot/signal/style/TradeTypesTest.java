package ai.tradepilot.signal.style;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.MarketDataProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for the trade types the AI may pick and their limits (ADR-0114). */
class TradeTypesTest {

  private static final Instant NOW = Instant.parse("2026-12-21T14:30:00Z");
  private static final TradeTypeSettings NO_SCALPS =
      new TradeTypeSettings(
          true, List.of(), Map.of("XAUTUSD", List.of(TradingStyle.SWING, TradingStyle.INTRADAY)));

  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final IndicatorCalculator indicators =
      new IndicatorCalculator(IndicatorSettings.defaults());
  private final MarketDataProperties marketData =
      new MarketDataProperties(
          true,
          List.of("XAUTUSD"),
          List.of("5m", "15m", "1h", "4h"),
          90,
          Duration.ofSeconds(15),
          2);

  @BeforeEach
  void setUp() {
    when(styles.styleOf("XAUTUSD")).thenReturn(TradingStyle.SCALP);
    when(styles.settings()).thenReturn(TradingStyleSettings.defaultSettings());
    // Each candle size has a steady range: 15 minute candles 6 points, hourly 14.
    when(candles.findLatest(eq("XAUTUSD"), eq(Timeframe.M15), any(), anyInt()))
        .thenReturn(steady(Timeframe.M15, 6));
    when(candles.findLatest(eq("XAUTUSD"), eq(Timeframe.H1), any(), anyInt()))
        .thenReturn(steady(Timeframe.H1, 14));
  }

  @Test
  void offersEveryTypeWithItsOwnChartsCandleRange() {
    TradeTypes types = types(TradeTypeSettings.defaults());

    List<TradeTypes.Limits> offered = types.offered("XAUTUSD", NOW, Timeframe.M5, 3);

    assertThat(offered)
        .extracting(TradeTypes.Limits::style)
        .containsExactly(TradingStyle.SCALP, TradingStyle.INTRADAY, TradingStyle.SWING);
    assertThat(offered.get(0).atr()).as("the read's own 5m range is reused").isEqualTo(3);
    assertThat(offered.get(1).timeframe()).isEqualTo(Timeframe.M15);
    assertThat(offered.get(1).atr()).isCloseTo(6, org.assertj.core.data.Offset.offset(0.01));
    assertThat(offered.get(2).timeframe()).isEqualTo(Timeframe.H1);
    assertThat(offered.get(2).atr()).isCloseTo(14, org.assertj.core.data.Offset.offset(0.01));
  }

  @Test
  void aSwingIsCheckedOnTheHourlyChart() {
    TradeTypes.Limits swing =
        types(TradeTypeSettings.defaults())
            .forChoice("XAUTUSD", TradingStyle.SWING, NOW, Timeframe.M5, 3);

    assertThat(swing.style()).isEqualTo(TradingStyle.SWING);
    assertThat(swing.horizon().timeframe()).isEqualTo(Timeframe.H1);
    // 1 to 3 hourly ranges: a 14-42 point stop, where a scalp allows 2.25-7.5.
    assertThat(swing.profile().maxStopAtr().doubleValue() * swing.atr())
        .isCloseTo(42, org.assertj.core.data.Offset.offset(0.1));
  }

  @Test
  void noTypeOrATypeNotAllowedFallsBackToTheInstrumentsStyle() {
    TradeTypes onlyScalpAndIntraday =
        types(
            new TradeTypeSettings(
                true, List.of(TradingStyle.SCALP, TradingStyle.INTRADAY), Map.of()));

    assertThat(onlyScalpAndIntraday.forChoice("XAUTUSD", null, NOW, Timeframe.M5, 3).style())
        .isEqualTo(TradingStyle.SCALP);
    assertThat(
            onlyScalpAndIntraday
                .forChoice("XAUTUSD", TradingStyle.SWING, NOW, Timeframe.M5, 3)
                .style())
        .isEqualTo(TradingStyle.SCALP);
    assertThat(onlyScalpAndIntraday.offered("XAUTUSD", NOW, Timeframe.M5, 3))
        .extracting(TradeTypes.Limits::style)
        .containsExactly(TradingStyle.SCALP, TradingStyle.INTRADAY);
  }

  @Test
  void aMarketWithoutScalpsGetsIntradayAndSwingOnly() {
    TradeTypes types = types(NO_SCALPS);

    assertThat(types.offered("XAUTUSD", NOW, Timeframe.M5, 3))
        .extracting(TradeTypes.Limits::style)
        .containsExactly(TradingStyle.INTRADAY, TradingStyle.SWING);
    // A scalp planned anyway, or no type at all, is held to the 15 minute chart's limits.
    for (TradingStyle chosen : new TradingStyle[] {TradingStyle.SCALP, null}) {
      TradeTypes.Limits limits = types.forChoice("XAUTUSD", chosen, NOW, Timeframe.M5, 3);
      assertThat(limits.style()).isEqualTo(TradingStyle.INTRADAY);
      assertThat(limits.timeframe()).isEqualTo(Timeframe.M15);
    }
    assertThat(types.codePlanClosed("XAUTUSD")).get().asString().contains("Scalp trades are off");
  }

  @Test
  void otherMarketsAndTheOffSwitchKeepScalps() {
    assertThat(NO_SCALPS.closedReason("BTCUSD", TradingStyle.SCALP)).isEmpty();
    assertThat(NO_SCALPS.closedReason("XAUTUSD", TradingStyle.SWING)).isEmpty();
    var off = new TradeTypeSettings(false, List.of(), NO_SCALPS.allowedBySymbol());
    assertThat(off.closedReason("XAUTUSD", TradingStyle.SCALP)).isEmpty();
    assertThat(types(TradeTypeSettings.defaults()).codePlanClosed("XAUTUSD")).isEmpty();
  }

  @Test
  void withTradeTypesOffOnlyTheInstrumentsStyleIsOffered() {
    TradeTypes off = types(TradeTypeSettings.off());

    assertThat(off.offered("XAUTUSD", NOW, Timeframe.M5, 3))
        .extracting(TradeTypes.Limits::style)
        .containsExactly(TradingStyle.SCALP);
    assertThat(off.forChoice("XAUTUSD", TradingStyle.SWING, NOW, Timeframe.M5, 3).style())
        .isEqualTo(TradingStyle.SCALP);
  }

  @Test
  void aTypeWithTooFewCandlesIsNotOffered() {
    when(candles.findLatest(eq("XAUTUSD"), eq(Timeframe.H1), any(), anyInt()))
        .thenReturn(steady(Timeframe.H1, 14).subList(0, 50));

    assertThat(types(TradeTypeSettings.defaults()).offered("XAUTUSD", NOW, Timeframe.M5, 3))
        .extracting(TradeTypes.Limits::style)
        .containsExactly(TradingStyle.SCALP, TradingStyle.INTRADAY);
  }

  private TradeTypes types(TradeTypeSettings settings) {
    return new TradeTypes(settings, styles, candles, indicators, marketData);
  }

  /** 400 flat candles of one size, each {@code range} points from low to high. */
  private static List<Candle> steady(Timeframe frame, double range) {
    List<Candle> list = new ArrayList<>();
    Instant start = frame.floor(NOW).minus(frame.duration().multipliedBy(400));
    for (int i = 0; i < 400; i++) {
      BigDecimal low = BigDecimal.valueOf(4000);
      BigDecimal high = low.add(BigDecimal.valueOf(range));
      list.add(
          new Candle(
              "XAUTUSD",
              frame,
              start.plus(frame.duration().multipliedBy(i)),
              low,
              high,
              low,
              high,
              BigDecimal.ONE));
    }
    return list;
  }
}
