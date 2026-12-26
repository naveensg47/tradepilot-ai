package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.setup.TestBars;
import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.SearchResult;
import ai.tradepilot.backtest.research.search.SearchStatus;
import ai.tradepilot.backtest.research.search.StrategySearchRepository;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Past signals come from the strategies in use first, spread out in time (ADR-0142). */
class SignalFinderTest {

  private static final UUID ME = UUID.randomUUID();
  private static final int CANDLES = 1500;
  private static final Duration GAP = Duration.ofHours(4);
  private static final Instant FROM = Instant.ofEpochSecond(TestBars.START + 600 * 900L);

  private final AdoptedStrategyRepository adopted = mock(AdoptedStrategyRepository.class);
  private final StrategySearchRepository searches = mock(StrategySearchRepository.class);
  private final ResearchInputs inputs = mock(ResearchInputs.class);
  private final SignalFinder finder =
      new SignalFinder(
          adopted,
          searches,
          inputs,
          Clock.fixed(Instant.ofEpochSecond(TestBars.START + CANDLES * 900L), ZoneOffset.UTC));

  /** A market that swings 40 points up and down every 20 candles. */
  @BeforeEach
  void market() {
    double[][] rows = new double[CANDLES][];
    for (int i = 0; i < CANDLES; i++) {
      double p = 1000 + 40 * Math.sin(i * Math.PI / 20);
      rows[i] = TestBars.bar(p, p + 3, p - 3, p + 1);
    }
    when(inputs.limits(ME)).thenReturn(mock(DisciplineSettings.class));
    when(inputs.costs(anyString(), anyInt(), any())).thenReturn(new CostModel(0, 0, 0, 0));
    when(inputs.rules(anyString(), any()))
        .thenReturn(new TradingRules(100, 1000, 1000, 0, ZoneId.of("UTC"), false));
    when(inputs.labelled(anyString(), any(), anyInt(), any()))
        .thenReturn(new ResearchInputs.Labelled(TestBars.of(rows), new byte[CANDLES]));
  }

  @Test
  void drawsFinishedTradesOfTheStrategyInUseWithAGapBetweenThem() {
    AdoptedStrategy own = own();
    when(adopted.active(ME)).thenReturn(List.of(own));

    List<SignalFinder.Found> found = find(100, List.of());

    assertThat(found).hasSizeGreaterThan(5).allMatch(f -> f.signal().strategy() == own);
    List<Instant> at = found.stream().map(SignalFinder.Found::at).sorted().toList();
    assertThat(at.getFirst()).isAfterOrEqualTo(FROM);
    for (int i = 1; i < at.size(); i++) {
      assertThat(Duration.between(at.get(i - 1), at.get(i))).isGreaterThanOrEqualTo(GAP);
    }
    assertThat(find(100, at)).as("nothing is asked twice").isEmpty();
    assertThat(find(3, List.of())).hasSize(3);
  }

  @Test
  void fillsUpWithOtherStrategiesTheSearchesFoundWorthUsing() {
    StrategySearchRun light = run(null);
    StrategySearchRun full =
        run(
            new SearchResult(
                List.of(),
                List.of(),
                3,
                List.of(
                    candidate("good", Verdict.PROMISING, "BTCUSD"),
                    candidate("bad", Verdict.FAILED, "BTCUSD"),
                    candidate("gold", Verdict.HELD_UP, "XAUTUSD")),
                1,
                null));
    when(searches.recent(any(), anyInt())).thenReturn(List.of(light));
    when(searches.find(ME, 9L)).thenReturn(Optional.of(full));

    assertThat(find(100, List.of()))
        .isNotEmpty()
        .allMatch(f -> f.signal().strategy().candidateId().equals("good"));
  }

  @Test
  void leavesOutWhatCannotBeAsked() {
    when(adopted.active(ME)).thenReturn(List.of(own()));

    assertThat(
            finder.find(
                ME,
                "BTCUSD",
                FROM,
                10,
                GAP,
                List.of(),
                (s, at) -> false,
                new Random(1),
                line -> {}))
        .isEmpty();
  }

  private List<SignalFinder.Found> find(int count, List<Instant> used) {
    return finder.find(
        ME, "BTCUSD", FROM, count, GAP, used, (s, at) -> true, new Random(1), line -> {});
  }

  private static AdoptedStrategy own() {
    return new AdoptedStrategy(
        5,
        "BTCUSD",
        TradingStyle.INTRADAY,
        SetupFamily.EMA_CROSS,
        Timeframe.M15,
        Map.of("fast", 9, "slow", 21),
        BigDecimal.TEN,
        new BigDecimal("20"),
        BigDecimal.ZERO,
        40,
        "own",
        null);
  }

  private static CandidateResult candidate(String id, Verdict verdict, String symbol) {
    SliceStats none = SliceStats.of(List.of(), 0, 1, 1);
    return new CandidateResult(
        id,
        symbol,
        TradingStyle.INTRADAY,
        SetupFamily.EMA_CROSS,
        Map.of("fast", 9, "slow", 21),
        "15m",
        10,
        20,
        0,
        40,
        none,
        none,
        none,
        0,
        0,
        verdict,
        List.of(),
        null,
        false,
        List.of(),
        null);
  }

  private static StrategySearchRun run(SearchResult result) {
    return new StrategySearchRun(
        9L, ME, SearchStatus.DONE, null, null, result, null, Instant.EPOCH, Instant.EPOCH);
  }
}
