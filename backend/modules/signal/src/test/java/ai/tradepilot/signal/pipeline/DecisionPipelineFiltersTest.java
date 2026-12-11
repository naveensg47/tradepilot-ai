package ai.tradepilot.signal.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupType;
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
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.filter.BigPictureReader;
import ai.tradepilot.signal.filter.BigPictureSettings;
import ai.tradepilot.signal.filter.BusyHours;
import ai.tradepilot.signal.filter.BusyHoursSettings;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.filter.FrameTrend;
import ai.tradepilot.signal.filter.Trend;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Tests the entry filters inside the decision pipeline (ADR-0033): busy hours before anything is
 * loaded, the big picture before the AI is asked, and the badge stored on every decision. The
 * filters are set to block the Swing style here so the pipeline's usual Swing fixtures apply.
 */
class DecisionPipelineFiltersTest {

  /** History start; its last hourly candle opens Thursday 2026-09-17 15:00 UTC (both open). */
  private static final Instant BUSY_START = Instant.parse("2026-09-01T00:00:00Z");

  private final CandleRepository candles = mock(CandleRepository.class);
  private final RegimeClassifier regimes = mock(RegimeClassifier.class);
  private final MarketContextService context = mock(MarketContextService.class);
  private final SetupJudge judge = mock(SetupJudge.class);
  private final InstrumentCatalog instruments = mock(InstrumentCatalog.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final SetupDetector detector = mock(SetupDetector.class);
  private final BigPictureReader reader = mock(BigPictureReader.class);
  private final SignalSettings settings = SignalSettings.defaults();
  private DecisionPipeline pipeline;
  private List<Candle> history;

  @BeforeEach
  void setUp() {
    pipeline = pipelineBlocking(TradingStyle.SWING);
    history = rising(400, BUSY_START);
    when(candles.findLatest(eq("BTCUSD"), eq(Timeframe.H1), any(), anyInt())).thenReturn(history);
    when(decisions.save(any())).thenAnswer(inv -> inv.<Decision>getArgument(0).withId(9));
    when(context.derivatives("BTCUSD")).thenReturn(Optional.empty());
    when(context.news("BTCUSD")).thenReturn(MarketNews.none());
    when(instruments.get("BTCUSD")).thenReturn(Fixtures.BTC);
    when(styles.styleOf("BTCUSD")).thenReturn(TradingStyle.SWING);
    when(styles.settings()).thenReturn(TradingStyleSettings.defaultSettings());
    when(regimes.classify(any()))
        .thenReturn(new RegimeAssessment(MarketRegime.TRENDING_UP, "test", 5));
    when(detector.detect(any(), any(), any(), any()))
        .thenReturn(Optional.of(new DetectedSetup(Direction.LONG, SetupType.BREAKOUT, "test")));
    when(judge.judge(any())).thenReturn(new JudgeResult.Unavailable("AI_DISABLED", "No key", null));
  }

  @Test
  void outsideBusyHoursTheMarketIsQuietAndNothingIsLoaded() {
    List<Candle> night = rising(400, Instant.parse("2026-08-31T12:00:00Z"));
    // last candle opens Thursday 2026-09-17 03:00 UTC: London 04:00, New York 23:00

    Decision decision = pipeline.decide(night.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.MARKET_QUIET);
    assertThat(decision.skipDetail()).startsWith("Market is quiet right now");
    verifyNoInteractions(judge, candles, reader);
  }

  @Test
  void aLongAgainstADownBigPictureIsSkippedWithoutAskingTheAi() {
    when(reader.read(eq("BTCUSD"), any())).thenReturn(picture(Trend.DOWN, Trend.DOWN));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.BIG_PICTURE_DISAGREES);
    assertThat(decision.skipDetail()).contains("Big picture is down (1h down, 4h down)");
    assertThat(decision.bigPicture().overall()).isEqualTo(Trend.DOWN);
    verifyNoInteractions(judge);
  }

  @Test
  void aMixedBigPictureHoldsBackBothDirections() {
    when(reader.read(eq("BTCUSD"), any())).thenReturn(picture(Trend.UP, Trend.DOWN));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.BIG_PICTURE_DISAGREES);
    assertThat(decision.skipDetail()).contains("mixed (1h up, 4h down)");
  }

  @Test
  void aLongWithAnUpBigPictureGoesToTheAi() {
    when(reader.read(eq("BTCUSD"), any())).thenReturn(picture(Trend.UP, Trend.UP));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.AI_UNAVAILABLE);
    assertThat(decision.bigPicture().plain()).isEqualTo("1h up, 4h up");
    verify(judge).judge(any());
  }

  @Test
  void otherStylesOnlyShowTheBadge() {
    pipeline = pipelineBlocking(TradingStyle.SCALP);
    when(reader.read(eq("BTCUSD"), any())).thenReturn(picture(Trend.DOWN, Trend.DOWN));

    Decision decision = pipeline.decide(history.getLast()).orElseThrow();

    assertThat(decision.skipReason()).isEqualTo(SkipReason.AI_UNAVAILABLE);
    assertThat(decision.bigPicture().overall()).isEqualTo(Trend.DOWN);
    verify(judge).judge(any());
  }

  /** A pipeline whose filters block one style. */
  private DecisionPipeline pipelineBlocking(TradingStyle style) {
    BigPictureSettings bp =
        new BigPictureSettings(true, Set.of(style), List.of("1h", "4h"), 20, 50, 250);
    EntryFilters filters =
        new EntryFilters(
            reader, bp, new BusyHours(new BusyHoursSettings(true, Set.of(style), List.of())));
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
        filters,
        Clock.fixed(Instant.parse("2026-12-07T10:00:05Z"), ZoneOffset.UTC));
  }

  /** A big picture from a 1h and a 4h trend. */
  private static BigPicture picture(Trend h1, Trend h4) {
    return BigPicture.of(
        List.of(new FrameTrend("1h", h1, 1, 1, 1, 250), new FrameTrend("4h", h4, 1, 1, 1, 250)));
  }

  /** A steadily rising hourly market starting at {@code start}. */
  private static List<Candle> rising(int count, Instant start) {
    List<Candle> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      double c = 100 * Math.pow(1.002, i) * (1 + 0.001 * Math.sin(i));
      double o = i == 0 ? c : list.get(i - 1).close().doubleValue();
      list.add(
          new Candle(
              "BTCUSD",
              Timeframe.H1,
              start.plusSeconds(3600L * i),
              bd(o),
              bd(Math.max(o, c) * 1.001),
              bd(Math.min(o, c) * 0.999),
              bd(c),
              bd(1000)));
    }
    return list;
  }

  private static BigDecimal bd(double value) {
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
  }
}
