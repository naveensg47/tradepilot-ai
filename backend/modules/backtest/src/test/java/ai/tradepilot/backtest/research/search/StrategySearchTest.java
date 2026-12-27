package ai.tradepilot.backtest.research.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.PlaybookRegime;
import java.time.Instant;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The search on synthetic BTC-like history: it tries the whole grid, chooses on training months
 * only, and runs two years of 5-minute candles fast enough to stay a background job of minutes.
 */
class StrategySearchTest {

  private static final long START = Instant.parse("2024-12-01T00:00:00Z").getEpochSecond();
  private static final CostModel COSTS = new CostModel(0.0002, 0.0005, 0.18, 0.5);
  private static final TradingRules RULES =
      new TradingRules(4, 6, 2, 3600, ZoneId.of("Asia/Kolkata"), false);

  @Test
  void choosesOnTrainingMonthsOnlyAndJudgesOnUnseenMonths() {
    ResearchSettings settings = ResearchSettings.defaults();
    Map<Timeframe, Bars> history = history(365, 42, Long.MAX_VALUE, 0);
    StrategySearch.Outcome first = search(settings, history, List.of(TradingStyle.INTRADAY));

    SearchWindow window = first.windows().getFirst();
    long changeFrom = window.split().getEpochSecond() + 15L * 86_400;
    // Same history, but the unseen months (from 15 days after the split) are a different market.
    Map<Timeframe, Bars> changed = history(365, 42, changeFrom, 7);
    StrategySearch.Outcome second = search(settings, changed, List.of(TradingStyle.INTRADAY));

    assertThat(ids(second)).isEqualTo(ids(first));
    assertThat(first.tested()).isEqualTo(2 * (2 + 2 + 2 + 2 + 2 + 4) * 2 * 3 * 2 * 2 / 2);
    for (CandidateResult c : first.candidates()) {
      assertThat(c.training().trades()).isGreaterThanOrEqualTo(settings.minTrainingTrades());
      assertThat(c.training().avgR()).isPositive();
      assertThat(c.style()).isEqualTo(TradingStyle.INTRADAY);
      assertThat(c.curve()).isNotEmpty();
      // ADR-0067: every result carries its checks, and "held up" means every check passed.
      assertThat(c.robustness()).isNotNull();
      assertThat(c.robustness().checks())
          .extracting(RobustnessReport.Check::code)
          .contains("UNSEEN_PROFIT", "SURVIVES_HIGHER_COSTS", "CONFIDENT_EDGE", "BEATS_LUCK");
      assertThat(c.verdict() == Verdict.HELD_UP).isEqualTo(c.robustness().allPassed());
    }
  }

  @Test
  void changingTheUnseenMonthsRightFromTheCutoffChangesNoTrainingResultOrChoice() {
    ResearchSettings settings = ResearchSettings.defaults();
    Map<Timeframe, Bars> history = history(365, 42, Long.MAX_VALUE, 0);
    StrategySearch.Outcome first = search(settings, history, List.of(TradingStyle.INTRADAY));
    long split = first.windows().getFirst().split().getEpochSecond();

    // R12: the market changes from the very first candle after the cutoff, so a trade entered
    // just before it closes on different prices. Training results and the choice must not move.
    Map<Timeframe, Bars> changed = history(365, 42, split, 7);
    StrategySearch.Outcome second = search(settings, changed, List.of(TradingStyle.INTRADAY));

    assertThat(second.windows().getFirst().split()).isEqualTo(first.windows().getFirst().split());
    assertThat(ids(second)).isEqualTo(ids(first));
    Map<String, CandidateResult> before =
        first.candidates().stream()
            .collect(Collectors.toMap(CandidateResult::id, java.util.function.Function.identity()));
    for (CandidateResult c : second.candidates()) {
      assertThat(c.training()).isEqualTo(before.get(c.id()).training());
    }
  }

  @Test
  void aStrategyThatCouldBeLuckIsOnlyPromising() {
    // Random prices with a slow drift: whatever looks good here must also beat the best of all
    // tries without skill, or it is not "held up" (ADR-0150).
    Map<Timeframe, Bars> history = history(365, 7, Long.MAX_VALUE, 0);
    StrategySearch.Outcome outcome =
        searchWith(
            ResearchSettings.defaults(), history, labels(history), List.of(TradingStyle.INTRADAY));

    assertThat(outcome.candidates()).isNotEmpty();
    for (CandidateResult c : outcome.candidates()) {
      Double pct = c.robustness().luckPct();
      assertThat(c.robustness().checks())
          .filteredOn(k -> k.code().equals(RobustnessReport.BEATS_LUCK))
          .singleElement()
          .satisfies(k -> assertThat(k.passed()).isEqualTo(pct != null && pct <= 5));
      if (c.robustness().allPassedButLuck() && !c.robustness().allPassed()) {
        assertThat(c.verdict()).isEqualTo(Verdict.PROMISING);
      }
    }
    for (PlaybookResult p : outcome.playbooks()) {
      assertThat(p.robustness().checks())
          .extracting(RobustnessReport.Check::code)
          .contains(RobustnessReport.BEATS_LUCK);
      assertThat(p.verdict() == Verdict.HELD_UP).isEqualTo(p.robustness().allPassed());
    }
  }

  @Test
  void neighbourMeanCountsMissingNeighboursAsZero() {
    double[][] grid = {{0.2, Double.NaN, 0.1}, {0.4, 0.3, -0.1}};

    // Neighbours of (0, 1): (1, 1) 0.3, (0, 0) 0.2, (0, 2) 0.1.
    assertThat(StrategySearch.neighbourMean(grid, 0, 1)).isCloseTo(0.2, within(1e-9));
    // Neighbours of (1, 0): (0, 0) 0.2 and (1, 1) 0.3.
    assertThat(StrategySearch.neighbourMean(grid, 1, 0)).isCloseTo(0.25, within(1e-9));
    // Neighbours of (0, 2): (1, 2) -0.1 and (0, 1) missing.
    assertThat(StrategySearch.neighbourMean(grid, 0, 2)).isCloseTo(-0.05, within(1e-9));
    assertThat(StrategySearch.neighbourMean(new double[][] {{0.5}}, 0, 0)).isNull();
    assertThat(StrategySearch.neighbourMean(null, 0, 0)).isNull();
  }

  @Test
  void searchesTwoYearsOfFiveMinuteCandlesForEveryStyleInUnderAMinute() {
    Map<Timeframe, Bars> history = history(730, 1, Long.MAX_VALUE, 0);
    long started = System.nanoTime();
    // With regime labels, as a real search runs: every strategy is also tried per market kind.
    StrategySearch.Outcome outcome =
        searchWith(
            ResearchSettings.defaults(), history, labels(history), List.of(TradingStyle.values()));
    long ms = (System.nanoTime() - started) / 1_000_000;

    assertThat(outcome.tested()).isGreaterThan(500);
    assertThat(ms).isLessThan(60_000);
    SearchWindow w = outcome.windows().getFirst();
    double unseenShare =
        (double) (w.to().getEpochSecond() - w.split().getEpochSecond())
            / (w.to().getEpochSecond() - w.from().getEpochSecond());
    assertThat(unseenShare).isBetween(0.29, 0.31);
  }

  @Test
  void buildsRegimePlaybooksWhosePartsTradeOnlyInTheirMarket() {
    ResearchSettings settings =
        new ResearchSettings(2, 30, 20, 10, 2, 20, 3, List.of("XAUTUSD"), null);
    Map<Timeframe, Bars> history = history(365, 7, Long.MAX_VALUE, 0);
    Map<Timeframe, byte[]> labels = labels(history);

    StrategySearch.Outcome withLabels =
        searchWith(settings, history, labels, List.of(TradingStyle.INTRADAY));
    StrategySearch.Outcome again =
        searchWith(settings, history, labels, List.of(TradingStyle.INTRADAY));
    StrategySearch.Outcome without = search(settings, history, List.of(TradingStyle.INTRADAY));

    assertThat(withLabels.tested()).isGreaterThan(without.tested());
    assertThat(withLabels.playbooks()).isNotEmpty();
    assertThat(again.playbooks())
        .extracting(PlaybookResult::id)
        .containsExactlyElementsOf(
            withLabels.playbooks().stream().map(PlaybookResult::id).toList());
    for (PlaybookResult p : withLabels.playbooks()) {
      assertThat(p.parts()).isNotEmpty();
      assertThat(p.training().trades()).isGreaterThanOrEqualTo(settings.minTrainingTrades());
      if (p.trending() != null) {
        assertThat(p.trending().regime()).isEqualTo(PlaybookRegime.TRENDING);
        assertThat(p.trending().byRegime())
            .extracting(RegimeSplit::market)
            .containsOnly("TRENDING");
      }
      if (p.ranging() != null) {
        assertThat(p.ranging().regime()).isEqualTo(PlaybookRegime.RANGING);
        assertThat(p.ranging().byRegime()).extracting(RegimeSplit::market).containsOnly("RANGING");
      }
      p.parts().forEach(part -> assertThat(part.timeframe()).isEqualTo(p.timeframe()));
    }
    // Strategies for every market skip choppy markets, as the live autopilot does.
    for (CandidateResult c : withLabels.candidates()) {
      assertThat(c.regime()).isNull();
      assertThat(c.byRegime()).extracting(RegimeSplit::market).doesNotContain("CHAOTIC");
    }
    assertThat(without.playbooks()).isEmpty();
    assertThat(without.candidates()).allSatisfy(c -> assertThat(c.byRegime()).isEmpty());
  }

  private static StrategySearch.Outcome searchWith(
      ResearchSettings settings,
      Map<Timeframe, Bars> bars,
      Map<Timeframe, byte[]> labels,
      List<TradingStyle> styles) {
    return new StrategySearch(settings)
        .run(
            List.of(new StrategySearch.SymbolInput("BTCUSD", bars, COSTS, RULES, labels)),
            styles,
            0.5,
            line -> {});
  }

  /**
   * Synthetic regime labels that follow the history's slow drift: up while it rises, down while it
   * falls, sideways near the turns, and a choppy day every few weeks.
   */
  private static Map<Timeframe, byte[]> labels(Map<Timeframe, Bars> history) {
    Map<Timeframe, byte[]> out = new EnumMap<>(Timeframe.class);
    history.forEach((tf, bars) -> {
      byte[] l = new byte[bars.size()];
      for (int i = 0; i < bars.size(); i++) {
        long fiveMinute = (bars.openTime(i) - START) / 300;
        double drift = Math.sin(fiveMinute / 5000.0);
        MarketRegime regime;
        if ((fiveMinute / 288) % 20 == 0) {
          regime = MarketRegime.CHAOTIC;
        } else if (drift > 0.3) {
          regime = MarketRegime.TRENDING_UP;
        } else if (drift < -0.3) {
          regime = MarketRegime.TRENDING_DOWN;
        } else {
          regime = MarketRegime.RANGING;
        }
        l[i] = RegimeLabels.code(regime);
      }
      out.put(tf, l);
    });
    return out;
  }

  private static StrategySearch.Outcome search(
      ResearchSettings settings, Map<Timeframe, Bars> bars, List<TradingStyle> styles) {
    return new StrategySearch(settings)
        .run(
            List.of(new StrategySearch.SymbolInput("BTCUSD", bars, COSTS, RULES)),
            styles,
            0.5,
            line -> {});
  }

  private static Set<String> ids(StrategySearch.Outcome outcome) {
    return outcome.candidates().stream().map(CandidateResult::id).collect(Collectors.toSet());
  }

  /**
   * A BTC-like random walk with slow trends, as 5m, 15m, 1h and 4h candles. From {@code changeFrom}
   * on, the walk uses another seed.
   */
  private static Map<Timeframe, Bars> history(int days, long seed, long changeFrom, long seed2) {
    int n = days * 288;
    long[] t = new long[n];
    double[] o = new double[n];
    double[] h = new double[n];
    double[] l = new double[n];
    double[] c = new double[n];
    Random random = new Random(seed);
    Random other = new Random(seed2);
    double price = 95_000;
    for (int i = 0; i < n; i++) {
      t[i] = START + i * 300L;
      Random r = t[i] >= changeFrom ? other : random;
      double drift = 25 * Math.sin(i / 5000.0);
      double open = price;
      double close = open + drift + r.nextGaussian() * 90;
      o[i] = open;
      c[i] = close;
      h[i] = Math.max(open, close) + r.nextDouble() * 40;
      l[i] = Math.min(open, close) - r.nextDouble() * 40;
      price = close;
    }
    Map<Timeframe, Bars> out = new EnumMap<>(Timeframe.class);
    Bars five = new Bars("BTCUSD", Timeframe.M5, t, o, h, l, c);
    out.put(Timeframe.M5, five);
    out.put(Timeframe.M15, aggregate(five, Timeframe.M15, 3));
    out.put(Timeframe.H1, aggregate(five, Timeframe.H1, 12));
    out.put(Timeframe.H4, aggregate(five, Timeframe.H4, 48));
    return out;
  }

  /** Groups {@code k} candles into one. */
  private static Bars aggregate(Bars b, Timeframe tf, int k) {
    int n = b.size() / k;
    long[] t = new long[n];
    double[] o = new double[n];
    double[] h = new double[n];
    double[] l = new double[n];
    double[] c = new double[n];
    for (int i = 0; i < n; i++) {
      int s = i * k;
      t[i] = b.openTime(s);
      o[i] = b.open(s);
      c[i] = b.close(s + k - 1);
      double hi = Double.NEGATIVE_INFINITY;
      double lo = Double.POSITIVE_INFINITY;
      for (int j = s; j < s + k; j++) {
        hi = Math.max(hi, b.high(j));
        lo = Math.min(lo, b.low(j));
      }
      h[i] = hi;
      l[i] = lo;
    }
    return new Bars(b.symbol(), tf, t, o, h, l, c);
  }
}
