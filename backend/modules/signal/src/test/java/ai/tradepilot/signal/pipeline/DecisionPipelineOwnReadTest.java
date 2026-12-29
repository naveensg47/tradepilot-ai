package ai.tradepilot.signal.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.Fixtures;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.ailed.AiLedRead;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.EntrySecondLook;
import ai.tradepilot.signal.ailed.ReadyTradeBook;
import ai.tradepilot.signal.ailed.ReadyTradeFirer;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import ai.tradepilot.signal.ailed.TypedPlanCheck;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.levelcalls.LevelOutlookBrief;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.style.TradeTypes;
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
import org.springframework.context.ApplicationEventPublisher;

/**
 * The AI's own read (ADR-0037): with no code setup, the AI still reads the market on the hour and
 * its own stop and targets become the plan once code has checked them.
 */
class DecisionPipelineOwnReadTest {

  private static final Instant START = Instant.parse("2026-09-01T00:00:00Z");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final RegimeClassifier regimes = mock(RegimeClassifier.class);
  private final MarketContextService context = mock(MarketContextService.class);
  private final SetupJudge judge = mock(SetupJudge.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final SetupDetector detector = mock(SetupDetector.class);
  private final SignalSettings settings = SignalSettings.defaults();
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private List<Candle> history;
  private double close;
  private double atr;

  @BeforeEach
  void setUp() {
    history = history(400);
    IndicatorSeries series =
        new IndicatorCalculator(IndicatorSettings.defaults()).calculate(history);
    close = history.getLast().close().doubleValue();
    atr = series.snapshotAt(series.lastIndex()).atr14();
    when(candles.findLatest(eq("BTCUSD"), eq(Timeframe.H1), any(), anyInt())).thenReturn(history);
    when(decisions.save(any())).thenAnswer(inv -> inv.<Decision>getArgument(0).withId(9));
    when(context.derivatives("BTCUSD")).thenReturn(Optional.empty());
    when(context.news("BTCUSD")).thenReturn(MarketNews.none());
    when(instruments.get("BTCUSD")).thenReturn(Fixtures.BTC);
    when(styles.current("BTCUSD")).thenReturn(Timeframe.H1);
    when(styles.styleOf("BTCUSD")).thenReturn(TradingStyle.SWING);
    when(styles.settings()).thenReturn(TradingStyleSettings.defaultSettings());
    when(styles.profileOf("BTCUSD"))
        .thenReturn(TradingStyleSettings.defaultSettings().profile(TradingStyle.SWING));
    when(detector.detect(any(), any(), any(), any())).thenReturn(Optional.empty());
    when(regimes.classify(any())).thenReturn(new RegimeAssessment(MarketRegime.RANGING, "test", 5));
  }

  @Test
  void withoutACodeSetupTheAiReadsTheMarketAndPlansItsOwnTrade() {
    AiTradePlan plan =
        new AiTradePlan(close - 1.5 * atr, close + 1.2 * atr, close + 2 * atr, close + 3 * atr);
    when(judge.judge(any())).thenReturn(trade(plan));

    Decision decision =
        pipeline(List.of("BTCUSD"), Duration.ofHours(1)).decide(history.getLast()).orElseThrow();

    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(decision.signal().levels().stop().doubleValue())
        .isCloseTo(close - 1.5 * atr, org.assertj.core.data.Offset.offset(1.0));
    assertThat(decision.signal().levels().target3().doubleValue())
        .isCloseTo(close + 3 * atr, org.assertj.core.data.Offset.offset(1.0));
    verify(judge)
        .judge(
            argThat(request ->
                request.aiLed()
                    && request.candidate() == null
                    && request.brief().contains("stop between")
                    && request.brief().contains("code's own scan")));
  }

  @Test
  void aConfirmedCodeSetupTradesTheAisOwnPlanAndUpdatesTheMap() {
    codeSetup();
    AiTradePlan plan =
        new AiTradePlan(
            close - 1.8 * atr,
            close + 1.5 * atr,
            close + 2.5 * atr,
            close + 3.5 * atr,
            TradingStyle.SWING);
    when(judge.judge(any())).thenReturn(trade(plan));
    AiLedRead read = spy(aiLed(List.of("BTCUSD"), Duration.ofHours(1), null));

    Decision decision = typed(read).decide(history.getLast()).orElseThrow();

    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(decision.signal().levels().stop().doubleValue())
        .isCloseTo(close - 1.8 * atr, org.assertj.core.data.Offset.offset(1.0));
    assertThat(decision.signal().horizon().style()).isEqualTo(TradingStyle.SWING);
    verify(judge)
        .judge(
            argThat(request ->
                request.candidate() != null
                    && request.brief().contains("trade types you may plan")));
    verify(read).arm(eq("BTCUSD"), eq(9L), any(), any(), anyDouble(), anyDouble(), any());
  }

  @Test
  void aConfirmedCodeSetupWithoutAPlanKeepsCodesPlanWithItsType() {
    codeSetup();
    when(judge.judge(any())).thenReturn(trade(null));

    Decision decision =
        typed(aiLed(List.of("BTCUSD"), Duration.ofHours(1), null))
            .decide(history.getLast())
            .orElseThrow();

    assertThat(decision.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(decision.signal().horizon().style()).isEqualTo(TradingStyle.SWING);
  }

  /** Code finds a buy in an uptrend, so the AI is asked to confirm it. */
  private void codeSetup() {
    // A steady rise, so no earlier swing high stands in the way of code's first target.
    history = history(400, 0);
    IndicatorSeries series =
        new IndicatorCalculator(IndicatorSettings.defaults()).calculate(history);
    close = history.getLast().close().doubleValue();
    atr = series.snapshotAt(series.lastIndex()).atr14();
    when(candles.findLatest(eq("BTCUSD"), eq(Timeframe.H1), any(), anyInt())).thenReturn(history);
    when(regimes.classify(any()))
        .thenReturn(new RegimeAssessment(MarketRegime.TRENDING_UP, "test", 5));
    when(detector.detect(any(), any(), any(), any()))
        .thenReturn(
            Optional.of(new DetectedSetup(Direction.LONG, SetupType.BREAKOUT, "test breakout")));
  }

  /** The pipeline with trade types on, every type measured on the hourly chart. */
  private DecisionPipeline typed(AiLedRead read) {
    TradeTypes.Limits swing =
        new TradeTypes.Limits(
            TradingStyle.SWING,
            TradingStyleSettings.defaultSettings().profile(TradingStyle.SWING),
            Timeframe.H1,
            atr);
    TradeTypes types = mock(TradeTypes.class);
    when(types.enabled()).thenReturn(true);
    when(types.offered(any(), any(), any(), anyDouble())).thenReturn(List.of(swing));
    when(types.forChoice(any(), any(), any(), any(), anyDouble())).thenReturn(swing);
    DecisionPipeline pipeline = pipeline(read);
    pipeline.useTradeTypes(
        new TypedPlanCheck(
            new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
            read,
            types));
    return pipeline;
  }

  @Test
  void everyReadGetsTheLevelFactsForThatClose() {
    LevelOutlookBrief levels = org.mockito.Mockito.mock(LevelOutlookBrief.class);
    when(levels.describe(any(), any(), org.mockito.ArgumentMatchers.anyDouble()))
        .thenReturn("Levels ahead:\n- resistance 3640\n");
    when(judge.judge(any())).thenReturn(trade(null));
    DecisionPipeline pipeline = pipeline(List.of("BTCUSD"), Duration.ofHours(1));
    pipeline.useLevelOutlook(levels);

    pipeline.decide(history.getLast());

    org.mockito.Mockito.verify(levels)
        .describe("BTCUSD", history.getLast().closeTime(), history.getLast().close().doubleValue());
    org.mockito.Mockito.verify(judge)
        .judge(
            org.mockito.ArgumentMatchers.argThat(
                r -> r.priceAction().endsWith("Levels ahead:\n- resistance 3640")));
  }

  @Test
  void theAiStayingOutIsStoredWithItsReason() {
    when(judge.judge(any()))
        .thenReturn(
            new JudgeResult.Judged(
                new SetupJudgement(
                    false, null, SetupType.NONE, 1, "-", "Middle of the range.", List.of(), null),
                new AiCallInfo("claude-opus-5-5", 1500, 300, 2000)));

    Decision decision =
        pipeline(List.of(), Duration.ofHours(1)).decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.NO_SETUP);
    assertThat(decision.skipDetail()).contains("Middle of the range");
  }

  @Test
  void anInstrumentTheAiDoesNotReadKeepsTheCodeSkip() {
    Decision decision =
        pipeline(List.of("XAUTUSD"), Duration.ofHours(1)).decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.NO_CODE_SETUP);
    verifyNoInteractions(judge);
  }

  @Test
  void betweenReadsTheCodeSkipStands() {
    Decision decision =
        pipeline(List.of(), Duration.ofHours(4))
            .decide(history.get(history.size() - 2))
            .orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.NO_CODE_SETUP);
    verifyNoInteractions(judge);
  }

  /** A waiting trade whose trigger just traded, and the firer that enters it. */
  private record Triggered(ArmedTrade trade, double price, ReadyTradeFirer firer) {}

  /** Reads the market, arms the AI's buy and lets the price reach its trigger. */
  private Triggered triggered(ReadyTradeRepository store) {
    when(store.save(any())).thenAnswer(inv -> inv.<ArmedTrade>getArgument(0).withId(1));
    when(store.close(anyLong(), any(), any(), any())).thenReturn(true);
    Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:05Z"), ZoneOffset.UTC);
    ReadyTradeBook book = new ReadyTradeBook(store, clock);
    double trigger = close + 0.5 * atr;
    ReadyTrade idea =
        new ReadyTrade(
            Direction.LONG,
            SetupType.BREAKOUT,
            4,
            trigger,
            trigger - 1.5 * atr,
            trigger + 1.2 * atr,
            trigger + 2 * atr,
            trigger + 3 * atr,
            45,
            "Buy a break above the range top.");
    when(judge.judge(any()))
        .thenReturn(
            new JudgeResult.Judged(
                new SetupJudgement(
                    false,
                    null,
                    SetupType.NONE,
                    1,
                    "-",
                    "Waiting for the break.",
                    List.of(),
                    null,
                    null,
                    List.of(idea)),
                new AiCallInfo("claude-opus-5-5", 1500, 300, 2000)));
    AiLedRead read = aiLed(List.of("BTCUSD"), Duration.ofHours(1), book);
    Decision source = pipeline(read).decide(history.getLast()).orElseThrow();
    when(decisions.findById(9)).thenReturn(Optional.of(source));

    assertThat(source.skipReason()).isEqualTo(SkipReason.NO_SETUP);
    assertThat(book.waiting("BTCUSD")).hasSize(1);
    assertThat(book.onPrice("BTCUSD", close)).isEmpty();
    List<ArmedTrade> fired = book.onPrice("BTCUSD", trigger + 1);
    assertThat(fired).hasSize(1);

    ReadyTradeFirer firer =
        new ReadyTradeFirer(
            decisions,
            store,
            new SetupEvaluator(settings, new LevelCalculator(settings), new PositionSizer()),
            new ChecklistScorer(),
            styles,
            instruments,
            new MarketHours(new MarketHoursSettings(Map.of())),
            read,
            events,
            clock);
    return new Triggered(fired.getFirst(), trigger + 1, firer);
  }

  @Test
  void aReadyTradeIsArmedAndFiresWhenThePriceReachesItsTrigger() {
    ReadyTradeRepository store = mock(ReadyTradeRepository.class);
    Triggered t = triggered(store);
    Decision signal = t.firer().fire(t.trade(), t.price()).orElseThrow();

    assertThat(signal.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(signal.signal().conviction()).isEqualTo(4);
    assertThat(signal.signal().checklist()).isNotNull();
    assertThat(signal.candleOpenTime().plus(signal.timeframe().duration()))
        .as("the signal is fresh: its candle closes now")
        .isEqualTo(Instant.parse("2026-12-07T10:00:05Z"));
    verify(events)
        .publishEvent(
            org.mockito.ArgumentMatchers.<Object>argThat(e -> e instanceof SignalCreatedEvent));
    verify(store).linkDecision(1, 9);
  }

  /** ADR-0134: the AI's second look finds the reason gone, so nothing is entered. */
  @Test
  void aSecondLookCanSkipAWaitingTrade() {
    Triggered t = triggered(mock(ReadyTradeRepository.class));
    t.firer()
        .useSecondLook((trade, source, plan, price) ->
            new EntrySecondLook.Look(true, "Price closed back below the range.", null));

    Decision skipped = t.firer().fireWithSecondLook(t.trade(), t.price()).orElseThrow();

    assertThat(skipped.outcome()).isEqualTo(DecisionOutcome.SKIPPED);
    assertThat(skipped.skipReason()).isEqualTo(SkipReason.REASON_GONE);
    assertThat(skipped.skipDetail()).isEqualTo("Price closed back below the range.");
    verify(events, never())
        .publishEvent(
            org.mockito.ArgumentMatchers.<Object>argThat(e -> e instanceof SignalCreatedEvent));
  }

  /** A trade the code checks refuse costs no AI call, and a re-entry is never looked at. */
  @Test
  void onlyAWaitingTradeThatPassedTheChecksGetsASecondLook() {
    Triggered t = triggered(mock(ReadyTradeRepository.class));
    EntrySecondLook look = mock(EntrySecondLook.class);
    t.firer().useSecondLook(look);

    Decision refused =
        t.firer().fireWithSecondLook(t.trade(), t.trade().idea().stop() - 1).orElseThrow();
    Decision reEntry = t.firer().fire(t.trade(), t.price()).orElseThrow();

    assertThat(refused.outcome()).isEqualTo(DecisionOutcome.SKIPPED);
    assertThat(reEntry.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    verifyNoInteractions(look);
  }

  /** The look takes seconds: the entry follows the price, unless it ran away or hit the stop. */
  @Test
  void afterTheLookTheEntryUsesThePriceNow() {
    Triggered t = triggered(mock(ReadyTradeRepository.class));
    double stop = t.trade().idea().stop();
    double ranAway = t.price() + 0.9 * atr;

    Decision moved = enteredWithPriceNow(t, BigDecimal.valueOf(t.price() - 2));
    Decision chasing = enteredWithPriceNow(t, BigDecimal.valueOf(ranAway));
    Decision unknown = enteredWithPriceNow(t, null);
    Decision stopped = enteredWithPriceNow(t, BigDecimal.valueOf(stop - 1));

    assertThat(moved.closePrice()).isEqualByComparingTo(BigDecimal.valueOf(t.price() - 2));
    assertThat(moved.judgement().keyFactors()).last().isEqualTo("Second look: still good.");
    assertThat(chasing.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(chasing.closePrice())
        .as("waits at the plan's price")
        .isEqualByComparingTo(BigDecimal.valueOf(t.price()));
    assertThat(unknown.outcome()).isEqualTo(DecisionOutcome.SIGNAL);
    assertThat(stopped.outcome()).isEqualTo(DecisionOutcome.SKIPPED);
    assertThat(stopped.skipDetail()).contains("went through the stop");
  }

  /** Fires with a look that says enter while the price moved to {@code now}. */
  private static Decision enteredWithPriceNow(Triggered t, BigDecimal now) {
    t.firer()
        .useSecondLook((trade, source, plan, price) ->
            new EntrySecondLook.Look(false, "Second look: still good.", now));
    return t.firer().fireWithSecondLook(t.trade(), t.price()).orElseThrow();
  }

  /** The pipeline with the AI's own read for the given instruments and pace. */
  private DecisionPipeline pipeline(List<String> symbols, Duration every) {
    return pipeline(aiLed(symbols, every, null));
  }

  /** The AI's own read for the given instruments and pace, with a ready-trade book or none. */
  private static AiLedRead aiLed(List<String> symbols, Duration every, ReadyTradeBook book) {
    AiLedSettings own =
        new AiLedSettings(
            true,
            symbols,
            every,
            every,
            List.of(),
            99,
            "1h",
            List.of(),
            new BigDecimal("0.8"),
            Map.of(),
            Map.of("BTCUSD", BigDecimal.TEN),
            BigDecimal.ZERO,
            Map.of());
    return new AiLedRead(
        own,
        () -> new AiBudgetStatus(BigDecimal.valueOf(5), BigDecimal.ONE, 5, BigDecimal.ONE),
        symbol -> "",
        null,
        book);
  }

  /** The pipeline with the given own read. */
  private DecisionPipeline pipeline(AiLedRead read) {
    return new DecisionPipeline(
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
        detector,
        new MarketHours(new MarketHoursSettings(Map.of())),
        EntryFilters.off(),
        null,
        read,
        Clock.fixed(Instant.parse("2026-12-07T10:00:05Z"), ZoneOffset.UTC));
  }

  /** The AI planning a long with its own prices. */
  private static JudgeResult trade(AiTradePlan plan) {
    return new JudgeResult.Judged(
        new SetupJudgement(
            true,
            Direction.LONG,
            SetupType.BREAK_RETEST,
            3,
            "Back below the broken level",
            "Broke and held the level.",
            List.of(),
            "Buying: price broke above a ceiling and held it.",
            plan),
        new AiCallInfo("claude-opus-5-5", 1800, 400, 3000));
  }

  /** An hourly Bitcoin market around 90,000 that drifts up and swings. */
  private static List<Candle> history(int count) {
    return history(count, 300);
  }

  /** The same market with swings of the given size. */
  private static List<Candle> history(int count, double swing) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double c = 90_000 + 20 * i + swing * Math.sin(i / 6.0);
      double open = i == 0 ? c : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
              Timeframe.H1,
              START.plusSeconds(3600L * i),
              bd(open),
              bd(Math.max(open, c) + 60),
              bd(Math.min(open, c) - 60),
              bd(c),
              bd(1000)));
    }
    return list;
  }

  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
  }
}
