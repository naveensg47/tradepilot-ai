package ai.tradepilot.backtest.research.search;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.engine.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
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
    assertThat(first.tested()).isEqualTo(2 * (2 + 2 + 2 + 2) * 2 * 3 * 2 * 2 / 2);
    for (CandidateResult c : first.candidates()) {
      assertThat(c.training().trades()).isGreaterThanOrEqualTo(settings.minTrainingTrades());
      assertThat(c.training().avgR()).isPositive();
      assertThat(c.style()).isEqualTo(TradingStyle.INTRADAY);
      assertThat(c.curve()).isNotEmpty();
    }
  }

  @Test
  void searchesTwoYearsOfFiveMinuteCandlesForEveryStyleInUnderAMinute() {
    Map<Timeframe, Bars> history = history(730, 1, Long.MAX_VALUE, 0);
    long started = System.nanoTime();
    StrategySearch.Outcome outcome =
        search(ResearchSettings.defaults(), history, List.of(TradingStyle.values()));
    long ms = (System.nanoTime() - started) / 1_000_000;

    assertThat(outcome.tested()).isGreaterThan(500);
    assertThat(ms).isLessThan(60_000);
    SearchWindow w = outcome.windows().getFirst();
    double unseenShare =
        (double) (w.to().getEpochSecond() - w.split().getEpochSecond())
            / (w.to().getEpochSecond() - w.from().getEpochSecond());
    assertThat(unseenShare).isBetween(0.29, 0.31);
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
   * A BTC-like random walk with slow trends, as 5m, 15m, 1h and 4h candles. From {@code
   * changeFrom} on, the walk uses another seed.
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
