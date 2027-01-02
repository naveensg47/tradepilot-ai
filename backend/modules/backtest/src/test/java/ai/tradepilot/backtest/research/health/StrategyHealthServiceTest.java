package ai.tradepilot.backtest.research.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.TestBars;
import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.adopt.AdoptionActor;
import ai.tradepilot.backtest.research.adopt.AdoptionService;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.RobustnessReport;
import ai.tradepilot.backtest.research.search.SearchResult;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.StrategySearchService;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The daily check: judges fresh replays, and replaces, retires or leaves alone. */
class StrategyHealthServiceTest {

  private static final UUID USER = UUID.randomUUID();
  private static final int CANDLES = 1500;

  private final AdoptedStrategyRepository adopted = mock(AdoptedStrategyRepository.class);
  private final AdoptionService adoption = mock(AdoptionService.class);
  private final StrategySearchService searches = mock(StrategySearchService.class);
  private final ResearchInputs inputs = mock(ResearchInputs.class);
  private final StrategyHealthRepository checks = mock(StrategyHealthRepository.class);
  private final Clock clock =
      Clock.fixed(Instant.ofEpochSecond(TestBars.START + CANDLES * 900L + 60), ZoneOffset.UTC);
  private final StrategyHealthService service =
      new StrategyHealthService(
          adopted, adoption, searches, inputs, checks, HealthSettings.defaults(), clock);

  @BeforeEach
  void inputs() {
    DisciplineSettings limits = mock(DisciplineSettings.class);
    when(limits.riskPct()).thenReturn(BigDecimal.ONE);
    when(inputs.limits(USER)).thenReturn(limits);
    when(inputs.costs(anyString(), anyInt(), any())).thenReturn(new CostModel(0, 0, 0, 0));
    when(inputs.rules(anyString(), any()))
        .thenReturn(new TradingRules(100, 1000, 1000, 0, ZoneId.of("UTC"), false));
    when(checks.save(eq(USER), any())).thenReturn(1L);
  }

  @Test
  void suggestionOnlyNeverReplacesOrRetiresEvenWithPassingAlternative() {
    when(adopted.active(USER)).thenReturn(List.of(strategy(SetupFamily.EMA_CROSS, "1", "100")));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(CANDLES));
    var alternative = search(Verdict.HELD_UP);
    when(searches.runNow(eq(USER), any())).thenReturn(alternative);
    var suggestions =
        new StrategyHealthService(
            adopted,
            adoption,
            searches,
            inputs,
            checks,
            new HealthSettings(true, "0 0 7 * * *", "Asia/Kolkata", 90, 8, false, 1),
            clock);
    var decision = suggestions.check(USER).getFirst();
    assertThat(decision.action()).isEqualTo(HealthAction.SUGGESTED);
    assertThat(decision.searchId()).isEqualTo(77L);
    verify(adoption, never()).adopt(any(), anyLong(), anyString(), any(), anyString());
    verify(adoption, never()).retire(any(), anyLong(), any(), anyString());
  }

  @Test
  void aStrategyWithTooFewSignalsIsLeftAlone() {
    AdoptedStrategy a = strategy(SetupFamily.EMA_CROSS, "1", "100");
    when(adopted.active(USER)).thenReturn(List.of(a));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(100));

    List<StrategyHealth> done = service.check(USER);

    assertThat(done)
        .singleElement()
        .satisfies(h -> {
          assertThat(h.status()).isEqualTo(HealthStatus.QUIET);
          assertThat(h.action()).isEqualTo(HealthAction.NONE);
        });
    verify(searches, never()).runNow(any(), any());
  }

  @Test
  void aBrokenStrategyIsReplacedByOneThatPassedEveryCheck() {
    // A one-point stop on a swinging market: nearly every trade is stopped out.
    AdoptedStrategy a = strategy(SetupFamily.EMA_CROSS, "1", "100");
    when(adopted.active(USER)).thenReturn(List.of(a));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(CANDLES));
    StrategySearchRun found = search(Verdict.HELD_UP);
    when(searches.runNow(eq(USER), any())).thenReturn(found);
    AdoptedStrategy replacement = strategy(SetupFamily.TREND_DIP, "8", "25");
    when(adoption.adopt(
            eq(USER), eq(77L), eq("better"), eq(AdoptionActor.HEALTH_CHECK), anyString()))
        .thenReturn(replacement);

    StrategyHealth h = service.check(USER).getFirst();

    assertThat(h.status()).isEqualTo(HealthStatus.BROKEN);
    assertThat(h.action()).isEqualTo(HealthAction.REPLACED);
    assertThat(h.searchId()).isEqualTo(77L);
    assertThat(h.report().outcome())
        .startsWith("Replaced by Emerald Stork (shallow dip in a trend on 15m candles");
    verify(adoption, never()).retire(any(), anyLong(), any(), anyString());
    verify(adoption, never()).retire(any(), anyLong());
  }

  @Test
  void aStrategyTheTraderPickedIsNeverSwitchedOrStopped() {
    AdoptedStrategy a = strategy(SetupFamily.EMA_CROSS, "1", "100");
    when(adopted.active(USER)).thenReturn(List.of(a));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(CANDLES));
    StrategySearchRun found = search(Verdict.HELD_UP);
    when(searches.runNow(eq(USER), any())).thenReturn(found);
    when(adoption.chosenByTrader(USER, 5L)).thenReturn(true);

    StrategyHealth h = service.check(USER).getFirst();

    assertThat(h.status()).isEqualTo(HealthStatus.BROKEN);
    assertThat(h.action()).isEqualTo(HealthAction.SUGGESTED);
    assertThat(h.report().outcome()).startsWith("You picked this strategy yourself");
    verify(adoption, never()).adopt(any(), anyLong(), anyString(), any(), anyString());
    verify(adoption, never()).retire(any(), anyLong(), any(), anyString());
  }

  @Test
  void aBrokenTraderPickWithNoReplacementKeepsRunning() {
    AdoptedStrategy a = strategy(SetupFamily.EMA_CROSS, "1", "100");
    when(adopted.active(USER)).thenReturn(List.of(a));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(CANDLES));
    StrategySearchRun found = search(Verdict.PROMISING);
    when(searches.runNow(eq(USER), any())).thenReturn(found);
    when(adoption.chosenByTrader(USER, 5L)).thenReturn(true);

    StrategyHealth h = service.check(USER).getFirst();

    assertThat(h.action()).isEqualTo(HealthAction.SUGGESTED);
    assertThat(h.report().outcome()).contains("keeps running").contains("Stop it in the app");
    verify(adoption, never()).retire(any(), anyLong(), any(), anyString());
  }

  @Test
  void aBrokenStrategyWithNoReplacementIsStopped() {
    AdoptedStrategy a = strategy(SetupFamily.EMA_CROSS, "1", "100");
    when(adopted.active(USER)).thenReturn(List.of(a));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(CANDLES));
    StrategySearchRun found = search(Verdict.PROMISING);
    when(searches.runNow(eq(USER), any())).thenReturn(found);

    StrategyHealth h = service.check(USER).getFirst();

    assertThat(h.action()).isEqualTo(HealthAction.RETIRED);
    verify(adoption).retire(eq(USER), eq(5L), eq(AdoptionActor.HEALTH_CHECK), anyString());
    ArgumentCaptor<StrategyHealth> saved = ArgumentCaptor.forClass(StrategyHealth.class);
    verify(checks).save(eq(USER), saved.capture());
    assertThat(saved.getValue().report().outcome()).contains("AI keeps reading the market");
  }

  @Test
  void aBrokenStrategyIsNotStoppedOnlyBecauseItsReplacementCouldBeLuck() {
    AdoptedStrategy a = strategy(SetupFamily.EMA_CROSS, "1", "100");
    when(adopted.active(USER)).thenReturn(List.of(a));
    when(inputs.labelled(anyString(), any(), anyInt(), any())).thenReturn(history(CANDLES));
    RobustnessReport couldBeLuck =
        new RobustnessReport(
            3,
            3,
            0.1,
            1.5,
            0.3,
            90,
            0.1,
            4,
            0.1,
            60.0,
            List.of(
                new RobustnessReport.Check("CONFIDENT_EDGE", true, "fine"),
                new RobustnessReport.Check(RobustnessReport.BEATS_LUCK, false, "could be luck")));
    StrategySearchRun found = search(Verdict.PROMISING, couldBeLuck);
    when(searches.runNow(eq(USER), any())).thenReturn(found);

    StrategyHealth h = service.check(USER).getFirst();

    assertThat(h.status()).isEqualTo(HealthStatus.BROKEN);
    assertThat(h.action()).isEqualTo(HealthAction.NONE);
    assertThat(h.report().outcome()).contains("could be luck");
    verify(adoption, never()).adopt(any(), anyLong(), anyString(), any(), anyString());
    verify(adoption, never()).retire(any(), anyLong(), any(), anyString());
  }

  /** A market that swings 40 points up and down every 20 candles. */
  private static ResearchInputs.Labelled history(int n) {
    double[][] rows = new double[n][];
    for (int i = 0; i < n; i++) {
      double p = 1000 + 40 * Math.sin(i * Math.PI / 20);
      rows[i] = TestBars.bar(p, p + 3, p - 3, p + 1);
    }
    Bars bars = TestBars.of(rows);
    return new ResearchInputs.Labelled(bars, new byte[n]);
  }

  private static AdoptedStrategy strategy(SetupFamily family, String stop, String target) {
    Map<String, Integer> params =
        family == SetupFamily.EMA_CROSS
            ? Map.of("fast", 3, "slow", 8)
            : Map.of("trend", 50, "level", 40);
    return new AdoptedStrategy(
        5,
        "BTCUSD",
        TradingStyle.INTRADAY,
        family,
        Timeframe.M15,
        params,
        new BigDecimal(stop),
        new BigDecimal(target),
        BigDecimal.ZERO,
        4,
        "old",
        Instant.EPOCH);
  }

  /** A focused search with one strategy of the given verdict that did well lately. */
  private static StrategySearchRun search(Verdict verdict) {
    return search(verdict, null);
  }

  /** The same with its checks. */
  private static StrategySearchRun search(Verdict verdict, RobustnessReport robustness) {
    SliceStats good = new SliceStats(20, 12, 60, 8, 0.4, 2.0, 2, 2, 8, 2);
    CandidateResult c =
        new CandidateResult(
            "better",
            "BTCUSD",
            TradingStyle.INTRADAY,
            SetupFamily.TREND_DIP,
            Map.of("trend", 50, "level", 40),
            "15m",
            8,
            25,
            0,
            24,
            good,
            good,
            good,
            3,
            3,
            verdict,
            List.of(),
            null,
            false,
            List.of(),
            robustness);
    StrategySearchRun run = mock(StrategySearchRun.class);
    SearchResult result = mock(SearchResult.class);
    when(result.candidates()).thenReturn(List.of(c));
    when(result.playbooks()).thenReturn(List.of());
    when(run.result()).thenReturn(result);
    when(run.id()).thenReturn(77L);
    return run;
  }
}
