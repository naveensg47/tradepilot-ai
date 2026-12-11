package ai.tradepilot.signal.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.JudgeResult;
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
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.levels.LevelCalculator;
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

  /** The pipeline with the AI's own read for the given instruments and pace. */
  private DecisionPipeline pipeline(List<String> symbols, Duration every) {
    AiLedSettings own =
        new AiLedSettings(
            true,
            symbols,
            every,
            new BigDecimal("0.8"),
            Map.of(),
            Map.of("BTCUSD", BigDecimal.TEN));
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
        mock(ApplicationEventPublisher.class),
        settings,
        styles,
        detector,
        new MarketHours(new MarketHoursSettings(Map.of())),
        EntryFilters.off(),
        null,
        new AiLedRead(
            own,
            () -> new AiBudgetStatus(BigDecimal.valueOf(5), BigDecimal.ONE, 5, BigDecimal.ONE)),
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
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double c = 90_000 + 20 * i + 300 * Math.sin(i / 6.0);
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
