package ai.tradepilot.signal.forming;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.adopted.StrategyProbe;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.multiday.MultiDayBreakouts;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** Tests which trades are shown as forming (ADR-0210), with the rules themselves mocked. */
class FormingTradesTest {

  private static final Instant NOW = Instant.parse("2027-01-04T10:20:00Z");
  private static final Instant HOUR = Instant.parse("2027-01-04T10:00:00Z");
  private static final String BTC = "BTCUSD";

  private final MultiDayBreakouts multiDay = mock(MultiDayBreakouts.class);
  private final AdoptedStrategies adopted = mock(AdoptedStrategies.class);
  private final StrategyProbe probe = mock(StrategyProbe.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final MarketHours hours = mock(MarketHours.class);
  private final AdoptedStrategy strategy =
      new AdoptedStrategy(
          5,
          BTC,
          TradingStyle.INTRADAY,
          SetupFamily.BREAKOUT,
          Timeframe.H1,
          Map.of("lookback", 20, "trend", 50),
          bd("400"),
          bd("800"),
          BigDecimal.ZERO,
          12,
          "abc",
          HOUR);

  private final FormingTrades forming =
      new FormingTrades(
          multiDay,
          adopted,
          probe,
          candles,
          instruments,
          hours,
          new StaticListableBeanFactory()
              .getBeanProvider(ai.tradepilot.signal.style.TradeTypeSettings.class),
          SignalSettings.defaults(),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void setUp() {
    when(multiDay.symbols()).thenReturn(List.of(BTC));
    when(multiDay.enabled()).thenReturn(true);
    when(multiDay.plans(BTC))
        .thenReturn(
            Optional.of(
                new MultiDayBreakouts.StartPlans(
                    levels("50000", "49000", "52000"), levels("45000", "46000", "43000"))));
    when(hours.closedReason(any(), any())).thenReturn(Optional.empty());
    when(instruments.get(BTC)).thenReturn(Fixtures.BTC);
    when(adopted.forSignals(any(), any())).thenReturn(Optional.empty());
    when(adopted.forSignals(BTC, TradingStyle.INTRADAY))
        .thenReturn(Optional.of(StrategyInForce.single(strategy)));
    when(probe.nearest(any(), any(), any(), any()))
        .thenReturn(Optional.of(new StrategyProbe.Near(strategy, Direction.SHORT, bd("47800"))));
    when(candles.findLatest(eq(BTC), eq(Timeframe.H1), eq(HOUR), anyInt()))
        .thenReturn(
            List.of(candle(Timeframe.H1, HOUR.minusSeconds(3600), 47000, 47500, 46900, 47400)));
    minutes(NOW);
  }

  @Test
  void listsTheNearestTradeFirstWithItsStopAndTarget() {
    FormingTrades.View view = forming.now();

    assertThat(view.watched()).isEqualTo(2);
    assertThat(view.trades()).hasSize(2);
    FormingTrade near = view.trades().getFirst();
    assertThat(near.direction()).isEqualTo(Direction.SHORT);
    assertThat(near.rule()).isEqualTo("Breakout");
    assertThat(near.start()).isEqualByComparingTo("47800");
    assertThat(near.stop()).isEqualByComparingTo("48200");
    assertThat(near.target()).isEqualByComparingTo("47000");
    assertThat(near.closesAt()).isEqualTo("2027-01-04T11:00:00Z");
    FormingTrade trend = view.trades().getLast();
    assertThat(trend.name()).isEqualTo("5-day breakout");
    assertThat(trend.direction()).as("the nearer of the two prices").isEqualTo(Direction.LONG);
    assertThat(trend.target()).isEqualByComparingTo("52000");
  }

  @Test
  void theRunningCandleIsBuiltFromItsMinutesSoFar() {
    forming.now();

    ArgumentCaptor<Candle> running = ArgumentCaptor.forClass(Candle.class);
    verify(probe).nearest(any(), any(), running.capture(), any());
    assertThat(running.getValue().openTime()).isEqualTo(HOUR);
    assertThat(running.getValue().open()).isEqualByComparingTo("47400");
    assertThat(running.getValue().high()).isEqualByComparingTo("48100");
    assertThat(running.getValue().low()).isEqualByComparingTo("47300");
    assertThat(running.getValue().close()).isEqualByComparingTo("48000");
  }

  @Test
  void aPauseLeavesOnlyTheTrendRuleAndOnlyWhereItMayStart() {
    when(hours.closedReason(any(), any())).thenReturn(Optional.of("Weekend"));
    when(multiDay.startsInPauses(BTC)).thenReturn(true);

    assertThat(forming.now().trades())
        .extracting(FormingTrade::name)
        .containsExactly("5-day breakout");
  }

  @Test
  void anOldPriceShowsNothing() {
    minutes(NOW.minusSeconds(1200));

    assertThat(forming.now().trades()).isEmpty();
    assertThat(forming.now().watched()).isZero();
  }

  @Test
  void aMissingCandleSilencesTheStrategyButNotTheTrendRule() {
    when(candles.findLatest(eq(BTC), eq(Timeframe.H1), eq(HOUR), anyInt()))
        .thenReturn(
            List.of(candle(Timeframe.H1, HOUR.minusSeconds(7200), 47000, 47500, 46900, 47400)));

    assertThat(forming.now().trades()).hasSize(1);
  }

  @Test
  void openPagesShareOneAnswer() {
    forming.now();
    forming.now();

    verify(probe, times(1)).nearest(any(), any(), any(), any());
  }

  /** Three 1 minute candles up to a moment, one of them from before the hour. */
  private void minutes(Instant until) {
    List<Candle> all =
        List.of(
            candle(Timeframe.M1, HOUR.minusSeconds(60), 47000, 49000, 46000, 47400),
            candle(Timeframe.M1, HOUR, 47400, 47600, 47300, 47500),
            candle(Timeframe.M1, until.minusSeconds(60), 47500, 48100, 47500, 48000));
    when(candles.findLatest(eq(BTC), eq(Timeframe.M1), eq(NOW), anyInt())).thenReturn(all);
    when(candles.findLatest(BTC, Timeframe.M1, NOW, 1)).thenReturn(all.subList(2, 3));
  }

  /** A candle. */
  private static Candle candle(Timeframe frame, Instant open, int o, int high, int low, int close) {
    return new Candle(
        BTC,
        frame,
        open,
        BigDecimal.valueOf(o),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.TEN);
  }

  /** Levels with one target. */
  private static TradeLevels levels(String entry, String stop, String target) {
    return new TradeLevels(
        bd(entry), bd(stop), bd(target), bd(target), bd(target), bd("1000"), bd("2"), null);
  }

  private static BigDecimal bd(String value) {
    return new BigDecimal(value);
  }
}
