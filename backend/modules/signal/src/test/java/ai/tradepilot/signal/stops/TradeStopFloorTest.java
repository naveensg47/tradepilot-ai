package ai.tradepilot.signal.stops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.decision.CostFloor;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** The closest stop: room for a normal 15 minute pullback, and never less than the costs need. */
class TradeStopFloorTest {

  private static final Instant NOW = Instant.parse("2026-12-22T05:30:00Z");
  private static final BigDecimal ENTRY = new BigDecimal("3600");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final IndicatorCalculator indicators =
      new IndicatorCalculator(IndicatorSettings.defaults());

  @SuppressWarnings("unchecked")
  private final ObjectProvider<CostFloor> costs = mock(ObjectProvider.class);

  @BeforeEach
  void setUp() {
    when(costs.getIfAvailable()).thenReturn((symbol, entry) -> new BigDecimal("3.45"));
  }

  @Test
  void aNormalPullbackOnThe15MinuteChartSetsTheFloor() {
    candlesOfRange(6);

    assertThat(floor(1.25).minStopPoints("XAUTUSD", ENTRY).doubleValue())
        .isCloseTo(7.5, within(0.01));
  }

  @Test
  void theCostsSetTheFloorWhenThePullbackIsSmaller() {
    candlesOfRange(2);

    assertThat(floor(1.25).minStopPoints("XAUTUSD", ENTRY)).isEqualByComparingTo("3.45");
  }

  @Test
  void aFailedReadOrTheSwitchOffLeavesTheCostFloor() {
    when(candles.findLatest(any(), any(), any(), anyInt()))
        .thenThrow(new IllegalStateException("database away"));

    assertThat(floor(1.25).minStopPoints("XAUTUSD", ENTRY)).isEqualByComparingTo("3.45");
    assertThat(floor(0).minStopPoints("XAUTUSD", ENTRY)).isEqualByComparingTo("3.45");
  }

  private TradeStopFloor floor(double multiple) {
    return new TradeStopFloor(
        new PullbackSettings("15m", multiple),
        candles,
        indicators,
        costs,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  /** Flat candles that each span {@code range} points. */
  private void candlesOfRange(double range) {
    int count = indicators.settings().minBars();
    List<Candle> list =
        IntStream.range(0, count)
            .mapToObj(i ->
                new Candle(
                    "XAUTUSD",
                    Timeframe.M15,
                    NOW.minusSeconds(900L * (count - i)),
                    ENTRY,
                    ENTRY.add(BigDecimal.valueOf(range / 2)),
                    ENTRY.subtract(BigDecimal.valueOf(range / 2)),
                    ENTRY,
                    BigDecimal.TEN))
            .toList();
    when(candles.findLatest(eq("XAUTUSD"), eq(Timeframe.M15), any(), anyInt())).thenReturn(list);
  }
}
