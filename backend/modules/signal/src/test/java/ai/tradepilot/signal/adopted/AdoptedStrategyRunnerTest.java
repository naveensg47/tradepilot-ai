package ai.tradepilot.signal.adopted;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.pipeline.MarketHoursSettings;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** Tests the adopted strategies beside the AI (ADR-0136) with real rules and mocked I/O. */
class AdoptedStrategyRunnerTest {

  private static final Instant START = Instant.parse("2026-09-01T00:00:00Z");
  private static final String BTC = "BTCUSD";

  private final AdoptedStrategies adopted = mock(AdoptedStrategies.class);
  private final StrategyTrades trades = mock(StrategyTrades.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final RegimeClassifier regimes = mock(RegimeClassifier.class);
  private final MarketContextService context = mock(MarketContextService.class);
  private final SetupJudge judge = mock(SetupJudge.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final SignalSettings settings = SignalSettings.defaults();
  private final List<Candle> wave = waveHistory(700);
  private final ExchangeGateway exchange = mock(ExchangeGateway.class);
  private AdoptedStrategyRunner runner;

  @BeforeEach
  void setUp() {
    runner = runner(true);
    when(adopted.forSignals(any(), any())).thenReturn(Optional.empty());
    when(decisions.save(any())).thenAnswer(inv -> inv.<Decision>getArgument(0).withId(7));
    when(context.derivatives(BTC)).thenReturn(Optional.empty());
    when(context.news(BTC)).thenReturn(MarketNews.none());
    when(instruments.get(BTC)).thenReturn(Fixtures.BTC);
    when(styles.settings()).thenReturn(TradingStyleSettings.defaultSettings());
    when(exchange.isTestnet()).thenReturn(true);
    regime(MarketRegime.RANGING);
  }

  /** The runner, with or without the need for the AI's yes on the testnet. */
  private AdoptedStrategyRunner runner(boolean aiMustAgreeOnTestnet) {
    return new AdoptedStrategyRunner(
        adopted,
        trades,
        candles,
        new IndicatorCalculator(IndicatorSettings.defaults()),
        regimes,
        context,
        judge,
        new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
        new ChecklistScorer(),
        mock(EventCalendar.class),
        instruments,
        decisions,
        events,
        settings,
        styles,
        new MarketHours(new MarketHoursSettings(Map.of())),
        EntryFilters.off(),
        OrderFlowCheck.off(),
        new AdoptedStrategySettings(aiMustAgreeOnTestnet),
        exchange,
        Clock.fixed(Instant.parse("2026-12-07T10:00:05Z"), ZoneOffset.UTC));
  }

  @Test
  void aStrategyOfATypeItsMarketDoesNotTakeStaysQuiet() {
    runner = runner(false);
    runner.useTradeTypes(
        new TradeTypeSettings(true, List.of(), Map.of(BTC, List.of(TradingStyle.INTRADAY))));
    Candle closed =
        adopt(TradingStyle.SWING, lastSignal(true), StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verify(decisions, never()).save(any());
    assertThat(runner.checks().getFirst().note()).contains("Swing trades are off");
  }

  @Test
  void onTheTestnetASignalIsTradedWithoutAskingTheAi() {
    runner = runner(false);
    int fire = lastSignal(true);
    Candle closed = adopt(TradingStyle.SWING, fire, StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verifyNoInteractions(judge);
    Decision decision = stored();
    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(decision.signal().direction()).isEqualTo(direction(fire));
    assertThat(decision.signal().conviction())
        .as("no extra size for an opinion nobody gave")
        .isEqualTo(styles.settings().profile(TradingStyle.SWING).minConviction());
    assertThat(decision.promptVersion()).isNull();
    assertThat(decision.aiCall()).isNull();
    assertThat(decision.judgement().reasoning()).contains("the AI was not asked");
    verify(decisions).attachFacts(anyLong(), argThat(facts -> facts.candidate() != null));
    verify(events).publishEvent(any(SignalCreatedEvent.class));
  }

  @Test
  void withTheRealAccountTheAiMustStillAgree() {
    runner = runner(false);
    when(exchange.isTestnet()).thenReturn(false);
    int fire = lastSignal(true);
    Candle closed = adopt(TradingStyle.SWING, fire, StrategyInForce.single(emaCross(null, false)));
    when(judge.judge(any()))
        .thenReturn(agree(direction(fire) == Direction.LONG ? Direction.SHORT : Direction.LONG));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verify(judge).judge(any());
    assertThat(stored().skipReason()).isEqualTo(SkipReason.NO_SETUP);
    verify(events, never()).publishEvent(any(SignalCreatedEvent.class));
  }

  @Test
  void aSignalTheAiAgreesWithIsTradedWithTheFixedStopAndTarget() {
    int fire = lastSignal(true);
    Direction fired = direction(fire);
    Candle closed = adopt(TradingStyle.SWING, fire, StrategyInForce.single(emaCross(null, false)));
    when(judge.judge(any())).thenReturn(agree(fired));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    Decision decision = stored();
    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    var signal = decision.signal();
    assertThat(signal.direction()).isEqualTo(fired);
    assertThat(signal.levels().stop()).isEqualByComparingTo(level(closed, "-2", fired));
    assertThat(signal.levels().target1()).isEqualByComparingTo(level(closed, "4", fired));
    assertThat(signal.levels().target3()).isEqualByComparingTo(signal.levels().target1());
    assertThat(signal.strategy().adoptedStrategyId()).isEqualTo(5L);
    assertThat(signal.strategy().timeStopBars()).isEqualTo(12);
    assertThat(signal.horizon().style()).isEqualTo(TradingStyle.SWING);
    assertThat(signal.horizon().timeframe()).isEqualTo(Timeframe.H1);
    assertThat(signal.checklist()).isNotNull();
    verify(judge)
        .judge(argThat(r -> r.candidate().reason().startsWith("Adopted strategy ema cross")));
    verify(decisions).attachFacts(anyLong(), argThat(facts -> facts.candidate() != null));
    verify(events).publishEvent(any(SignalCreatedEvent.class));
    verify(events).publishEvent(any(DecisionRecordedEvent.class));
    assertThat(note()).contains("passed on to the safety checks");
  }

  @Test
  void itsDecisionNeverTakesThePlaceOfTheAisOwnReadOfTheSameCandle() {
    Candle closed = wave.getLast();

    List<Instant> keys =
        List.of(TradingStyle.values()).stream()
            .map(s -> AdoptedStrategyRunner.key(closed, s))
            .toList();

    assertThat(keys).doesNotHaveDuplicates().doesNotContain(closed.openTime());
    assertThat(keys)
        .allSatisfy(k -> {
          assertThat(Timeframe.H1.floor(k)).isEqualTo(closed.openTime());
          assertThat(k.getNano()).as("a fired ready trade's key is a whole second").isPositive();
        });
  }

  @Test
  void withoutASignalNothingIsStoredAndTheAiIsNotAsked() {
    Candle closed =
        adopt(TradingStyle.SWING, lastSignal(false), StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verify(decisions, never()).save(any());
    verifyNoInteractions(judge, events);
    assertThat(note()).isEqualTo("No signal on the last 1h candle.");
  }

  @Test
  void theAiMustAgreeWithTheDirection() {
    int fire = lastSignal(true);
    Candle closed = adopt(TradingStyle.SWING, fire, StrategyInForce.single(emaCross(null, false)));
    when(judge.judge(any()))
        .thenReturn(agree(direction(fire) == Direction.LONG ? Direction.SHORT : Direction.LONG));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    assertThat(stored().skipReason()).isEqualTo(SkipReason.NO_SETUP);
    verify(events, never()).publishEvent(any(SignalCreatedEvent.class));
  }

  @Test
  void aSignalOnATakenMarketIsStoredWithoutAskingTheAi() {
    when(trades.marketTaken(BTC)).thenReturn(true);
    Candle closed =
        adopt(
            TradingStyle.INTRADAY, lastSignal(true), StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    Decision decision = stored();
    assertThat(decision.skipReason()).isEqualTo(SkipReason.MARKET_TAKEN);
    assertThat(decision.skipDetail())
        .startsWith("Your intraday strategy ")
        .contains("another trade is already running");
    verifyNoInteractions(judge);
  }

  @Test
  void aStrategyOnTrialOnlyPractises() {
    runner = runner(false);
    when(adopted.onTrial(5L)).thenReturn(true);
    Candle closed =
        adopt(TradingStyle.SWING, lastSignal(true), StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    assertThat(stored().skipReason()).isEqualTo(SkipReason.ON_TRIAL);
    assertThat(stored().skipDetail()).contains("still on trial").contains("without an order");
    verify(events, never()).publishEvent(any(SignalCreatedEvent.class));
    verifyNoInteractions(judge);
  }

  @Test
  void aMarketTakenWhileTheAiWasAskedIsNotTradedTwice() {
    int fire = lastSignal(true);
    Candle closed = adopt(TradingStyle.SWING, fire, StrategyInForce.single(emaCross(null, false)));
    when(trades.marketTaken(BTC)).thenReturn(false, true);
    when(judge.judge(any())).thenReturn(agree(direction(fire)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    assertThat(stored().skipReason()).isEqualTo(SkipReason.MARKET_TAKEN);
    verify(events, never()).publishEvent(any(SignalCreatedEvent.class));
  }

  @Test
  void everyFilledSlotOnTheCandleSizeRunsLongestTradeFirst() {
    int fire = lastSignal(true);
    Candle closed = adopt(TradingStyle.SWING, fire, StrategyInForce.single(emaCross(null, false)));
    adopt(TradingStyle.INTRADAY, fire, StrategyInForce.single(emaCross(null, false)));
    when(judge.judge(any())).thenReturn(agree(direction(fire)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    ArgumentCaptor<Decision> saved = ArgumentCaptor.forClass(Decision.class);
    verify(decisions, times(2)).save(saved.capture());
    assertThat(saved.getAllValues())
        .extracting(d -> d.signal().horizon().style())
        .containsExactly(TradingStyle.SWING, TradingStyle.INTRADAY);
    assertThat(runner.checks()).hasSize(2);
  }

  @Test
  void aStrategyOnAnotherCandleSizeIsLeftAlone() {
    Candle hour =
        adopt(TradingStyle.SWING, lastSignal(true), StrategyInForce.single(emaCross(null, false)));
    Candle quarter =
        new Candle(
            BTC,
            Timeframe.M15,
            hour.openTime(),
            hour.open(),
            hour.high(),
            hour.low(),
            hour.close(),
            hour.volume());

    runner.onCandleClosed(new CandleClosedEvent(quarter, quarter.closeTime()));

    verifyNoInteractions(candles, judge);
    assertThat(runner.checks()).isEmpty();
  }

  @Test
  void aCandleSeenLateOrARepeatedOneStartsNothing() {
    Candle closed =
        adopt(TradingStyle.SWING, lastSignal(true), StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(
        new CandleClosedEvent(closed, closed.closeTime().plus(Duration.ofHours(1)), true));
    when(decisions.exists(BTC, Timeframe.H1, closed.openTime().plusMillis(3))).thenReturn(true);
    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verify(decisions, never()).save(any());
    verifyNoInteractions(judge);
  }

  @Test
  void aChoppyMarketMeansStandAside() {
    regime(MarketRegime.CHAOTIC);
    Candle closed =
        adopt(TradingStyle.SWING, lastSignal(true), StrategyInForce.single(emaCross(null, false)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verify(decisions, never()).save(any());
    assertThat(note()).contains("choppy");
  }

  @Test
  void aPlaybookTradesOnlyTheMarketsItHasAStrategyFor() {
    int fire = lastSignal(true);
    Candle closed =
        adopt(
            TradingStyle.SWING,
            fire,
            new StrategyInForce(List.of(emaCross(PlaybookRegime.TRENDING, false))));
    when(judge.judge(any())).thenReturn(agree(direction(fire)));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));
    assertThat(note()).contains("no strategy for sideways markets");
    verifyNoInteractions(judge);

    regime(MarketRegime.TRENDING_UP);
    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));
    verify(judge)
        .judge(argThat(r -> r.candidate().reason().contains("trending part of a playbook")));
  }

  @Test
  void aWithTheTrendOnlyPartSkipsASignalAgainstTheTrend() {
    int fire = lastSignal(true);
    regime(
        direction(fire) == Direction.LONG ? MarketRegime.TRENDING_DOWN : MarketRegime.TRENDING_UP);
    Candle closed =
        adopt(
            TradingStyle.SWING,
            fire,
            new StrategyInForce(List.of(emaCross(PlaybookRegime.TRENDING, true))));

    runner.onCandleClosed(new CandleClosedEvent(closed, closed.closeTime()));

    verifyNoInteractions(judge);
    assertThat(note()).contains("against the trend");
  }

  /** Puts a strategy in a slot and serves the hourly history up to {@code index}. */
  private Candle adopt(TradingStyle style, int index, StrategyInForce strategy) {
    List<Candle> upTo = wave.subList(0, index + 1);
    when(candles.findLatest(eq(BTC), eq(Timeframe.H1), any(), anyInt())).thenReturn(upTo);
    when(adopted.forSignals(BTC, style)).thenReturn(Optional.of(strategy));
    return upTo.getLast();
  }

  /** The one decision stored. */
  private Decision stored() {
    ArgumentCaptor<Decision> saved = ArgumentCaptor.forClass(Decision.class);
    verify(decisions).save(saved.capture());
    return saved.getValue();
  }

  /** The one note kept. */
  private String note() {
    assertThat(runner.checks()).hasSize(1);
    return runner.checks().getFirst().note();
  }

  /** A price some points from the close, in the trade's direction. */
  private static BigDecimal level(Candle closed, String points, Direction direction) {
    return LevelCalculator.roundToTick(
        closed.close().add(new BigDecimal(points).multiply(BigDecimal.valueOf(direction.sign()))),
        Fixtures.BTC.tickSize(),
        RoundingMode.HALF_UP);
  }

  private void regime(MarketRegime regime) {
    when(regimes.classify(any())).thenReturn(new RegimeAssessment(regime, "test", 5));
  }

  /** An EMA 9/21 cross on hourly candles; with a regime it is a playbook part. */
  private static AdoptedStrategy emaCross(PlaybookRegime regime, boolean withTrendOnly) {
    return new AdoptedStrategy(
        5L,
        BTC,
        TradingStyle.SWING,
        SetupFamily.EMA_CROSS,
        Timeframe.H1,
        Map.of("fast", 9, "slow", 21),
        new BigDecimal("2"),
        new BigDecimal("4"),
        BigDecimal.ZERO,
        12,
        "BTCUSD-1h-EMA_CROSS-test",
        START,
        regime,
        withTrendOnly,
        regime == null ? null : "playbook-1");
  }

  /** The strategy's signals over the wave. */
  private byte[] signals() {
    return SetupRules.signals(
        SetupFamily.EMA_CROSS,
        Map.of("fast", 9, "slow", 21),
        new IndicatorCache(Bars.of(BTC, Timeframe.H1, wave)));
  }

  private Direction direction(int index) {
    return signals()[index] > 0 ? Direction.LONG : Direction.SHORT;
  }

  /** The last candle from 400 on that signals (or does not). */
  private int lastSignal(boolean fires) {
    byte[] signals = signals();
    for (int i = signals.length - 1; i >= 400; i--) {
      if ((signals[i] != 0) == fires) {
        return i;
      }
    }
    throw new IllegalStateException("No such candle in the test history");
  }

  /** An AI verdict that agrees on a trade in a direction. */
  private static JudgeResult agree(Direction direction) {
    return new JudgeResult.Judged(
        new SetupJudgement(
            true,
            direction,
            SetupType.MOMENTUM_CONTINUATION,
            4,
            "-",
            "Agree.",
            List.of(),
            "Trading with the strategy."),
        new AiCallInfo("claude-opus-5-5", 1500, 400, 3000));
  }

  /** An hourly market swinging around 150, so the averages cross every few days. */
  private static List<Candle> waveHistory(int count) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double close = 150 + 10 * Math.sin(i / 15.0);
      double open = i == 0 ? close : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              BTC,
              Timeframe.H1,
              START.plusSeconds(3600L * i),
              bd(open),
              bd(Math.max(open, close) + 0.2),
              bd(Math.min(open, close) - 0.2),
              bd(close),
              bd(1000)));
    }
    return list;
  }

  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
  }
}
