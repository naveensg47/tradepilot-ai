package ai.tradepilot.signal.targetcheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.levels.LevelCalculator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests the target check end to end on a steadily rising synthetic market. */
class TargetCheckTest {

  private static final Instant NOW = Instant.parse("2026-12-09T00:00:00Z");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final PastSignalReader signals = mock(PastSignalReader.class);
  private TargetCheck check;

  @BeforeEach
  void setUp() {
    check =
        new TargetCheck(
            candles,
            new IndicatorCalculator(IndicatorSettings.defaults()),
            new RegimeClassifier(RegimeSettings.defaults()),
            new LevelCalculator(SignalSettings.defaults()),
            instruments,
            signals,
            new MarketDataProperties(
                true, List.of("BTCUSD"), List.of("15m", "1h"), 90, Duration.ofSeconds(15), 2),
            new TargetCheckSettings(Map.of("BTCUSD", new BigDecimal("200")), 20, 24),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(instruments.get("BTCUSD")).thenReturn(Fixtures.BTC);
    when(candles.findRange(eq("BTCUSD"), eq(Timeframe.M15), any(), any()))
        .thenReturn(rising(Timeframe.M15, 4 * 24 * 40));
    when(candles.findRange(eq("BTCUSD"), eq(Timeframe.H1), any(), any()))
        .thenReturn(rising(Timeframe.H1, 24 * 40));
  }

  @Test
  void aSteadyUptrendReachesASmallTargetBeforeTheStop() {
    when(signals.find(eq("BTCUSD"), any(), any())).thenReturn(List.of());

    TargetCheckReport report = check.run("BTCUSD", new BigDecimal("200"));

    assertThat(report.trendSetups())
        .extracting(TargetCheckRow::timeframe)
        .containsExactly(Timeframe.M15, Timeframe.H1);
    TargetCheckRow quarter = report.trendSetups().getFirst();
    assertThat(quarter.setups()).isPositive();
    assertThat(quarter.reachedTarget()).isEqualTo(quarter.setups());
    assertThat(quarter.hitRatePct()).isEqualByComparingTo("100");
    assertThat(quarter.averageResultPoints()).isEqualByComparingTo("200");
    assertThat(report.signals().setups()).isZero();
  }

  @Test
  void fiveMinuteSwingIsStillImmatureAfterThreeHours() {
    when(signals.find(eq("BTCUSD"), any(), any()))
        .thenReturn(
            List.of(
                new PastSignal(
                    Timeframe.M5,
                    Timeframe.H1,
                    NOW.minus(Duration.ofHours(3)),
                    Direction.LONG,
                    new BigDecimal("96000"),
                    new BigDecimal("95000"),
                    new BigDecimal("97000"))));

    assertThat(check.run("BTCUSD", new BigDecimal("200")).signals().setups()).isZero();
  }

  @Test
  void realSignalsUseTheirOwnEntryAndStop() {
    Candle anchor = rising(Timeframe.H1, 24 * 40).get(24 * 30);
    BigDecimal entry = anchor.close();
    when(signals.find(eq("BTCUSD"), any(), any()))
        .thenReturn(
            List.of(
                new PastSignal(
                    Timeframe.H1,
                    Timeframe.H1,
                    anchor.openTime(),
                    Direction.LONG,
                    entry,
                    entry.subtract(new BigDecimal("1000")),
                    entry.add(new BigDecimal("1000")))));

    TargetCheckReport report = check.run("BTCUSD", new BigDecimal("200"));

    assertThat(report.signals().setups() + report.signals().notFilled()).isEqualTo(1);
  }

  @Test
  void aRepeatedQuestionIsAnsweredFromTheCache() {
    when(signals.find(eq("BTCUSD"), any(), any())).thenReturn(List.of());

    TargetCheckReport first = check.run("BTCUSD", new BigDecimal("200"));
    TargetCheckReport second = check.run("BTCUSD", new BigDecimal("200.0"));

    assertThat(second).isSameAs(first);
    verify(candles, times(1)).findRange(eq("BTCUSD"), eq(Timeframe.H1), any(), any());
  }

  @Test
  void rejectsUnknownInstrumentsAndNonPositiveTargets() {
    assertThatThrownBy(() -> check.run("ETHUSD", BigDecimal.TEN))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> check.run("BTCUSD", BigDecimal.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** Candles rising about 25 points per 15 minutes from 90,000, ending at NOW. */
  private static List<Candle> rising(Timeframe size, int count) {
    List<Candle> list = new ArrayList<>();
    long minutes = size.duration().toMinutes();
    Instant start = NOW.minus(size.duration().multipliedBy(count));
    for (int i = 0; i < count; i++) {
      double perBar = 25.0 * minutes / 15;
      double close = 90_000 + perBar * i + 5 * Math.sin(i);
      double open = i == 0 ? close : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
              size,
              start.plus(Duration.ofMinutes(minutes * i)),
              bd(open),
              bd(Math.max(open, close) + perBar * 0.3),
              bd(Math.min(open, close) - perBar * 0.3),
              bd(close),
              bd(1000)));
    }
    return list;
  }

  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
  }
}
