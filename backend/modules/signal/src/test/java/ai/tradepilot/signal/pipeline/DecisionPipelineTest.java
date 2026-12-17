package ai.tradepilot.signal.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import ai.tradepilot.analysis.judge.claude.SetupPromptBuilder;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.FearGreed;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.checklist.CheckStatus;
import ai.tradepilot.signal.checklist.ChecklistItem;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Tests the pipeline's branches with real indicator and rule code and mocked I/O. */
class DecisionPipelineTest {

  private static final Instant START = Instant.parse("2026-09-01T00:00:00Z");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final RegimeClassifier regimes = mock(RegimeClassifier.class);
  private final MarketContextService context = mock(MarketContextService.class);
  private final SetupJudge judge = mock(SetupJudge.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final EventCalendar calendar = mock(EventCalendar.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final SignalSettings settings = SignalSettings.defaults();
  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final SetupDetector detector = mock(SetupDetector.class);
  private final MarketHours openAlways = new MarketHours(new MarketHoursSettings(Map.of()));
  private DecisionPipeline pipeline;
  private List<Candle> history;

  @BeforeEach
  void setUp() {
    pipeline =
        new DecisionPipeline(
            candles,
            new IndicatorCalculator(IndicatorSettings.defaults()),
            regimes,
            context,
            judge,
            new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
            new ChecklistScorer(),
            calendar,
            instruments,
            decisions,
            events,
            settings,
            styles,
            detector,
            openAlways,
            Clock.fixed(Instant.parse("2026-12-07T10:00:05Z"), ZoneOffset.UTC));
    history = risingHistory(400);
    when(candles.findLatest(eq("BTCUSD"), eq(Timeframe.H1), any(), anyInt())).thenReturn(history);
    when(decisions.save(any())).thenAnswer(inv -> inv.<Decision>getArgument(0).withId(7));
    when(context.derivatives("BTCUSD")).thenReturn(Optional.empty());
    when(context.news("BTCUSD")).thenReturn(MarketNews.none());
    when(instruments.get("BTCUSD")).thenReturn(Fixtures.BTC);
    when(styles.current("BTCUSD")).thenReturn(Timeframe.H1);
    when(styles.styleOf("BTCUSD")).thenReturn(TradingStyle.SWING);
    when(styles.settings()).thenReturn(TradingStyleSettings.defaultSettings());
    when(detector.detect(any(), any(), any(), any()))
        .thenReturn(
            Optional.of(new DetectedSetup(Direction.LONG, SetupType.BREAKOUT, "test breakout")));
  }

  @Test
  void withoutACodeSetupTheAiIsNotAsked() {
    regime(MarketRegime.TRENDING_UP);
    when(detector.detect(any(), any(), any(), any())).thenReturn(Optional.empty());

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.NO_CODE_SETUP);
    verifyNoInteractions(judge);
  }

  @Test
  void theAiSeesTheCodeCandidate() {
    regime(MarketRegime.TRENDING_UP);
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));

    pipeline.decide(history.getLast());

    verify(judge)
        .judge(
            argThat(request ->
                request.candidate() != null
                    && request.candidate().direction() == Direction.LONG
                    && request.candidate().style().equals("SWING")
                    && request.candidate().stop() != null));
  }

  @Test
  void aClosedMarketIsSkippedBeforeAnything() {
    pipeline =
        new DecisionPipeline(
            candles,
            new IndicatorCalculator(IndicatorSettings.defaults()),
            regimes,
            context,
            judge,
            new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
            new ChecklistScorer(),
            calendar,
            instruments,
            decisions,
            events,
            settings,
            styles,
            detector,
            new MarketHours(
                new MarketHoursSettings(
                    Map.of(
                        "BTCUSD",
                        new MarketHoursSettings.WeeklyClosure(
                            ZoneId.of("UTC"),
                            DayOfWeek.MONDAY,
                            LocalTime.MIDNIGHT,
                            DayOfWeek.SUNDAY,
                            LocalTime.of(23, 59))))),
            Clock.systemUTC());

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.MARKET_CLOSED);
    verifyNoInteractions(judge, candles);
  }

  @Test
  void chaoticMarketIsSkippedWithoutAskingTheAi() {
    regime(MarketRegime.CHAOTIC);

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.REGIME_CHAOTIC);
    verifyNoInteractions(judge);
    verify(events).publishEvent(new DecisionRecordedEvent(decision));
  }

  @Test
  void aiOutageIsRecordedAsASkip() {
    regime(MarketRegime.TRENDING_UP);
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SKIPPED);
    assertThat(decision.skipReason()).isEqualTo(SkipReason.AI_UNAVAILABLE);
    assertThat(decision.skipDetail()).startsWith("AI_DISABLED");
    assertThat(decision.indicators()).isNotNull();
  }

  @Test
  void validLongBecomesASignalAndIsAnnounced() {
    regime(MarketRegime.TRENDING_UP);
    when(judge.judge(any()))
        .thenReturn(
            new JudgeResult.Judged(
                new SetupJudgement(
                    true,
                    Direction.LONG,
                    SetupType.BREAKOUT,
                    4,
                    "Back below 120",
                    "Breakout.",
                    List.of(),
                    "Buying: the price broke out of its range."),
                new AiCallInfo("claude-opus-5-5", 1500, 400, 3000)));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(decision.signal().levels().stop()).isLessThan(decision.closePrice());
    assertThat(decision.promptVersion()).isEqualTo(SetupPromptBuilder.PROMPT_VERSION);
    assertThat(decision.signal().checklist()).isNotNull();
    assertThat(decision.signal().checklist().items()).hasSize(9);
    verify(events).publishEvent(new SignalCreatedEvent(decision));
  }

  @Test
  void highImpactEventSoonFailsTheEventItem() {
    regime(MarketRegime.TRENDING_UP);
    when(calendar.highImpactBetween(any(), any()))
        .thenReturn(
            List.of(
                new EconomicEvent(
                    1L,
                    "US CPI",
                    Instant.parse("2026-12-07T11:00:00Z"),
                    EventImpact.HIGH,
                    "MANUAL",
                    null,
                    Instant.parse("2026-12-01T00:00:00Z"))));
    when(judge.judge(any()))
        .thenReturn(
            new JudgeResult.Judged(
                new SetupJudgement(
                    true,
                    Direction.LONG,
                    SetupType.BREAKOUT,
                    4,
                    "Back below 120",
                    "Breakout.",
                    List.of(),
                    "Buying."),
                new AiCallInfo("claude-opus-5-5", 1500, 400, 3000)));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.signal().checklist().items())
        .anySatisfy(e -> {
          assertThat(e.item()).isEqualTo(ChecklistItem.EVENT_CLEAR);
          assertThat(e.status()).isEqualTo(CheckStatus.FAIL);
          assertThat(e.detail()).contains("US CPI");
        });
  }

  @Test
  void newsGoesToTheAiAndIsStoredWithTheDecision() {
    regime(MarketRegime.TRENDING_UP);
    MarketNews news =
        new MarketNews(
            List.of(), new FearGreed(30, "Fear", Instant.parse("2026-12-07T00:00:00Z")), null);
    when(context.news("BTCUSD")).thenReturn(news);
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));

    pipeline.decide(history.getLast());

    verify(judge).judge(argThat(request -> request.news().equals(news)));
    verify(decisions).attachNews(7, news);
  }

  @Test
  void withoutNewsNothingExtraIsStored() {
    regime(MarketRegime.TRENDING_UP);
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));

    pipeline.decide(history.getLast());

    verify(decisions, never()).attachNews(anyLong(), any());
  }

  @Test
  void tooLittleHistoryIsSkipped() {
    when(candles.findLatest(any(), any(), any(), anyInt())).thenReturn(history.subList(0, 100));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.INSUFFICIENT_HISTORY);
    verifyNoInteractions(judge, regimes);
  }

  @Test
  void repeatedEventIsIgnored() {
    Candle last = history.getLast();
    when(decisions.exists("BTCUSD", Timeframe.H1, last.openTime())).thenReturn(true);

    pipeline.onCandleClosed(new CandleClosedEvent(last, Instant.now()));

    verify(decisions, never()).save(any());
    verifyNoInteractions(judge);
  }

  @Test
  void closesOfOtherCandleSizesAreIgnored() {
    when(styles.current("BTCUSD")).thenReturn(Timeframe.M15);

    pipeline.onCandleClosed(new CandleClosedEvent(history.getLast(), Instant.now()));

    verifyNoInteractions(judge, decisions, candles);
  }

  @Test
  void aLateCloseIsStoredAsASkipWithoutAskingTheAi() {
    Candle last = history.getLast();

    pipeline.onCandleClosed(new CandleClosedEvent(last, last.closeTime().plusSeconds(300), true));

    org.mockito.ArgumentCaptor<Decision> saved =
        org.mockito.ArgumentCaptor.forClass(Decision.class);
    verify(decisions).save(saved.capture());
    assertThat(saved.getValue().skipReason()).isEqualTo(SkipReason.LATE_CLOSE);
    assertThat(saved.getValue().skipDetail()).contains("300 s after it closed");
    verifyNoInteractions(judge, regimes, detector);
  }

  @Test
  void aCloseAnnouncedTwiceIsReadOnce() {
    regime(MarketRegime.TRENDING_UP);
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));
    rememberSavedDecisions();
    Candle last = history.getLast();
    CandleClosedEvent event = new CandleClosedEvent(last, last.closeTime().plusSeconds(5));

    pipeline.onCandleClosed(event);
    pipeline.onCandleClosed(event);

    verify(judge, org.mockito.Mockito.times(1)).judge(any());
    verify(decisions, org.mockito.Mockito.times(1)).save(any());
  }

  @Test
  void aLateCloseAnnouncedTwiceIsStoredOnce() {
    rememberSavedDecisions();
    Candle last = history.getLast();
    CandleClosedEvent late = new CandleClosedEvent(last, last.closeTime().plusSeconds(600), true);

    pipeline.onCandleClosed(late);
    pipeline.onCandleClosed(late);

    verify(decisions, org.mockito.Mockito.times(1)).save(any());
    verifyNoInteractions(judge);
  }

  /** Makes the mock store answer "already decided" once a decision for that candle is saved. */
  private void rememberSavedDecisions() {
    java.util.Set<String> saved = java.util.concurrent.ConcurrentHashMap.newKeySet();
    org.mockito.Mockito.doAnswer(
            inv -> {
              Decision d = inv.getArgument(0);
              saved.add(d.symbol() + d.timeframe() + d.candleOpenTime());
              return d.withId(7);
            })
        .when(decisions)
        .save(any());
    org.mockito.Mockito.doAnswer(inv ->
            saved.contains(
                inv.<String>getArgument(0)
                    + inv.<Timeframe>getArgument(1)
                    + inv.<Instant>getArgument(2)))
        .when(decisions)
        .exists(any(), any(), any());
  }

  @Test
  void realClassifierRunsEndToEnd() {
    pipeline =
        new DecisionPipeline(
            candles,
            new IndicatorCalculator(IndicatorSettings.defaults()),
            new RegimeClassifier(RegimeSettings.defaults()),
            context,
            judge,
            new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
            new ChecklistScorer(),
            calendar,
            instruments,
            decisions,
            events,
            settings,
            styles,
            detector,
            openAlways,
            Clock.systemUTC());
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.regime()).isEqualTo(MarketRegime.TRENDING_UP);
  }

  @Test
  void anAdoptedStrategyTradesItsOwnSignalWithItsFixedStopAndTarget() {
    regime(MarketRegime.RANGING);
    List<Candle> wave = waveHistory(700);
    int fire = lastIndexWhere(emaCrossSignals(wave), true);
    Candle closed = adoptOn(wave, fire);
    Direction fired = emaCrossSignals(wave)[fire] > 0 ? Direction.LONG : Direction.SHORT;
    when(judge.judge(any())).thenReturn(agree(fired));

    Decision decision = pipeline.decide(closed).orElseThrow();

    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    var signal = decision.signal();
    BigDecimal sign = BigDecimal.valueOf(fired.sign());
    assertThat(signal.direction()).isEqualTo(fired);
    assertThat(signal.setupType()).isEqualTo(SetupType.MOMENTUM_CONTINUATION);
    BigDecimal tick = Fixtures.BTC.tickSize();
    assertThat(signal.levels().stop())
        .isEqualByComparingTo(
            LevelCalculator.roundToTick(
                closed.close().subtract(new BigDecimal("2").multiply(sign)),
                tick,
                RoundingMode.HALF_UP));
    assertThat(signal.levels().target1())
        .isEqualByComparingTo(
            LevelCalculator.roundToTick(
                closed.close().add(new BigDecimal("4").multiply(sign)),
                tick,
                RoundingMode.HALF_UP));
    assertThat(signal.levels().target3()).isEqualByComparingTo(signal.levels().target1());
    assertThat(signal.strategy().adoptedStrategyId()).isEqualTo(5L);
    assertThat(signal.strategy().timeStopBars()).isEqualTo(12);
    verify(judge)
        .judge(argThat(r -> r.candidate().reason().startsWith("Adopted strategy ema cross")));
    verifyNoInteractions(detector);
  }

  @Test
  void anAdoptedStrategyWithoutASignalSkipsWithoutAskingTheAi() {
    regime(MarketRegime.TRENDING_UP);
    List<Candle> wave = waveHistory(700);
    Candle closed = adoptOn(wave, lastIndexWhere(emaCrossSignals(wave), false));

    Decision decision = pipeline.decide(closed).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.NO_CODE_SETUP);
    assertThat(decision.skipDetail()).contains("adopted strategy");
    verifyNoInteractions(judge, detector);
  }

  @Test
  void theAiMustAgreeWithTheAdoptedStrategysDirection() {
    regime(MarketRegime.RANGING);
    List<Candle> wave = waveHistory(700);
    int fire = lastIndexWhere(emaCrossSignals(wave), true);
    Candle closed = adoptOn(wave, fire);
    Direction other = emaCrossSignals(wave)[fire] > 0 ? Direction.SHORT : Direction.LONG;
    when(judge.judge(any())).thenReturn(agree(other));

    Decision decision = pipeline.decide(closed).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.NO_SETUP);
    assertThat(decision.skipDetail()).startsWith("The strategy signals");
  }

  @Test
  void aPlaybookWithoutAStrategyForTheMarketStandsAsideWithoutAskingTheAi() {
    regime(MarketRegime.RANGING);
    List<Candle> wave = waveHistory(700);
    Candle closed =
        adoptOn(
            wave,
            lastIndexWhere(emaCrossSignals(wave), true),
            new StrategyInForce(List.of(emaCross(PlaybookRegime.TRENDING, false))));

    Decision decision = pipeline.decide(closed).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.PLAYBOOK_STANDS_ASIDE);
    assertThat(decision.skipDetail()).contains("sideways");
    verifyNoInteractions(judge, detector);
  }

  @Test
  void aPlaybookUsesItsSidewaysStrategyInASidewaysMarket() {
    regime(MarketRegime.RANGING);
    List<Candle> wave = waveHistory(700);
    int fire = lastIndexWhere(emaCrossSignals(wave), true);
    Candle closed =
        adoptOn(
            wave,
            fire,
            new StrategyInForce(
                List.of(
                    emaCross(PlaybookRegime.TRENDING, false),
                    emaCross(PlaybookRegime.RANGING, false))));
    Direction direction = emaCrossSignals(wave)[fire] > 0 ? Direction.LONG : Direction.SHORT;
    when(judge.judge(any())).thenReturn(agree(direction));

    pipeline.decide(closed).orElseThrow();

    verify(judge)
        .judge(argThat(r -> r.candidate().reason().contains("sideways part of a playbook")));
  }

  @Test
  void aWithTheTrendOnlyPartSkipsASignalAgainstTheTrend() {
    List<Candle> wave = waveHistory(700);
    int fire = lastIndexWhere(emaCrossSignals(wave), true);
    regime(emaCrossSignals(wave)[fire] > 0 ? MarketRegime.TRENDING_DOWN : MarketRegime.TRENDING_UP);
    Candle closed =
        adoptOn(wave, fire, new StrategyInForce(List.of(emaCross(PlaybookRegime.TRENDING, true))));

    Decision decision = pipeline.decide(closed).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.COUNTER_TREND);
    verifyNoInteractions(judge);
  }

  /** Adopts an EMA 9/21 cross on hourly candles and serves the history up to {@code index}. */
  private Candle adoptOn(List<Candle> wave, int index) {
    return adoptOn(wave, index, StrategyInForce.single(emaCross(null, false)));
  }

  /** Adopts a strategy or playbook and serves the history up to {@code index}. */
  private Candle adoptOn(List<Candle> wave, int index, StrategyInForce inForce) {
    List<Candle> upTo = wave.subList(0, index + 1);
    when(candles.findLatest(eq("BTCUSD"), eq(Timeframe.H1), any(), anyInt())).thenReturn(upTo);
    when(styles.adoptedFor("BTCUSD")).thenReturn(Optional.of(inForce));
    return upTo.getLast();
  }

  /** An EMA 9/21 cross on hourly candles; with a regime it is a playbook part. */
  private static AdoptedStrategy emaCross(PlaybookRegime regime, boolean withTrendOnly) {
    return new AdoptedStrategy(
        regime == PlaybookRegime.RANGING ? 6L : 5L,
        "BTCUSD",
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

  /** The EMA 9/21 cross signals of a history, the rule the adopted strategy uses. */
  private static byte[] emaCrossSignals(List<Candle> history) {
    return SetupRules.signals(
        SetupFamily.EMA_CROSS,
        Map.of("fast", 9, "slow", 21),
        new IndicatorCache(Bars.of("BTCUSD", Timeframe.H1, history)));
  }

  /** The last index from 400 on whose signal fires (or does not). */
  private static int lastIndexWhere(byte[] signals, boolean fires) {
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

  /** An hourly market swinging around 150, so the EMAs cross every few days. */
  private static List<Candle> waveHistory(int count) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double close = 150 + 10 * Math.sin(i / 15.0);
      double open = i == 0 ? close : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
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

  private void regime(MarketRegime regime) {
    when(regimes.classify(any())).thenReturn(new RegimeAssessment(regime, "test", 5));
  }

  /** A steadily rising hourly market. */
  private static List<Candle> risingHistory(int count) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double close = 100 * Math.pow(1.002, i) * (1 + 0.001 * Math.sin(i));
      double open = i == 0 ? close : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
              Timeframe.H1,
              START.plusSeconds(3600L * i),
              bd(open),
              bd(Math.max(open, close) * 1.001),
              bd(Math.min(open, close) * 0.999),
              bd(close),
              bd(1000)));
    }
    return list;
  }

  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
  }
}
