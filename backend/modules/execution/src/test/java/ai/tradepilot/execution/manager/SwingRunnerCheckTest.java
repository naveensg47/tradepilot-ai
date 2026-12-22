package ai.tradepilot.execution.manager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.priceaction.MarketStructure;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.priceaction.Structure;
import ai.tradepilot.analysis.priceaction.StructureBreak;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.risk.quiet.HolidayMode;
import ai.tradepilot.risk.quiet.QuietMarketRepository;
import ai.tradepilot.risk.quiet.QuietMarketSettings;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.filter.BigPictureReader;
import ai.tradepilot.signal.filter.Trend;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** When the bigger charts agree strongly enough for a scalp to run on as a swing (ADR-0121). */
class SwingRunnerCheckTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:20:00Z");

  private final QuietMarketRepository switches = mock(QuietMarketRepository.class);
  private final BigPictureReader bigPicture = mock(BigPictureReader.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final PriceActionReader structure = mock(PriceActionReader.class);
  private QuietMarkets quiet;
  private SwingRunnerCheck check;
  private List<Candle> hourly;
  private List<Candle> fourHourly;

  @BeforeEach
  void setUp() {
    when(switches.find()).thenReturn(Optional.empty());
    quiet = new QuietMarkets(switches, Clock.systemUTC());
    check =
        new SwingRunnerCheck(
            quiet,
            bigPicture,
            candles,
            structure,
            new IndicatorCalculator(IndicatorSettings.defaults()),
            new SwingRunnerSettings(new BigDecimal("6")));
    hourly = flat(Timeframe.H1);
    fourHourly = flat(Timeframe.H4);
    when(candles.findLatest(any(), eq(Timeframe.H1), any(), anyInt())).thenReturn(hourly);
    when(candles.findLatest(any(), eq(Timeframe.H4), any(), anyInt())).thenReturn(fourHourly);
    trend(Trend.UP);
    structures(Structure.UP, Structure.SIDEWAYS);
  }

  @Test
  void runsOnWhenBothTrendsAgreeAndNoChartStepsTheOtherWay() {
    assertThat(check.check("XAUTUSD", Direction.LONG, NOW))
        .hasValueSatisfying(r -> {
          // Every candle is 10 points tall, so the hourly ATR is 10 and the target 6 x 10 away.
          assertThat(r.atr().doubleValue()).isBetween(9.99, 10.01);
          assertThat(r.targetDistance().doubleValue()).isBetween(59.9, 60.1);
        });
  }

  @Test
  void staysAScalpAgainstOrWithoutAClearTrend() {
    assertThat(check.check("XAUTUSD", Direction.SHORT, NOW)).isEmpty();
    trend(Trend.MIXED);
    assertThat(check.check("XAUTUSD", Direction.LONG, NOW)).isEmpty();
  }

  @Test
  void staysAScalpWhenOneBigChartStepsTheOtherWay() {
    structures(Structure.UP, Structure.DOWN);

    assertThat(check.check("XAUTUSD", Direction.LONG, NOW)).isEmpty();
  }

  @Test
  void staysAScalpWhenSwitchedOffOrUnreadable() {
    when(bigPicture.read(any(), any())).thenThrow(new IllegalStateException("down"));
    assertThat(check.check("XAUTUSD", Direction.LONG, NOW)).isEmpty();

    trendAgain();
    quiet.change(new QuietMarketSettings(HolidayMode.AUTO, true, false));
    assertThat(check.check("XAUTUSD", Direction.LONG, NOW)).isEmpty();
  }

  /** Makes the reader answer again after it failed. */
  private void trendAgain() {
    org.mockito.Mockito.reset(bigPicture);
    trend(Trend.UP);
  }

  private void trend(Trend overall) {
    when(bigPicture.read(any(), any())).thenReturn(new BigPicture(overall, List.of()));
  }

  private void structures(Structure h1, Structure h4) {
    when(structure.structureOf(hourly))
        .thenReturn(new MarketStructure(h1, StructureBreak.NONE, 0, 0));
    when(structure.structureOf(fourHourly))
        .thenReturn(new MarketStructure(h4, StructureBreak.NONE, 0, 0));
  }

  /** 300 candles, each 10 points tall around the same price. */
  private static List<Candle> flat(Timeframe tf) {
    List<Candle> list = new ArrayList<>();
    Instant first = tf.floor(NOW).minus(tf.duration().multipliedBy(300));
    for (int i = 0; i < 300; i++) {
      Duration offset = tf.duration().multipliedBy(i);
      list.add(
          new Candle(
              "XAUTUSD",
              tf,
              first.plus(offset),
              new BigDecimal("4000"),
              new BigDecimal("4005"),
              new BigDecimal("3995"),
              new BigDecimal("4000"),
              BigDecimal.ONE));
    }
    return list;
  }
}
