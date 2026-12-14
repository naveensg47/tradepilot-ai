package ai.tradepilot.backtest.mapreplay;

import ai.tradepilot.backtest.mapreplay.MapReplayReport.Split;
import ai.tradepilot.backtest.mapreplay.MapReplayReport.Stats;
import ai.tradepilot.backtest.mapreplay.MapReplayReport.WindowSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Adds up replay results into the report's numbers (ADR-0063). Pure functions. */
public final class MapReplaySummary {

  /** Ideas listed in the report. */
  public static final int IDEA_ROWS = 100;

  /** Fewest trades for which a 95% range is shown; fewer make the range meaningless. */
  public static final int MIN_TRADES_FOR_RANGE = 10;

  /** z value of a two-sided 95% range. */
  private static final double Z95 = 1.96;

  private MapReplaySummary() {}

  /**
   * Summarises one window.
   *
   * @param window which window
   * @param results that window's results
   * @return counts and both rules' results
   */
  public static WindowSummary window(ReplayWindow window, List<ReplayResult> results) {
    return new WindowSummary(
        window,
        results.size(),
        count(results, ReplayOutcome.NO_DATA),
        count(results, ReplayOutcome.NOT_TRIGGERED),
        count(results, ReplayOutcome.STOPPED_FIRST),
        count(results, ReplayOutcome.CHASED),
        count(results, ReplayOutcome.STILL_OPEN),
        stats(results, r -> r.tp1R(), r -> r.tp1Points()),
        stats(results, r -> r.planR(), r -> r.planPoints()));
  }

  /**
   * Results of the finished trades by one rule.
   *
   * @param results results, any outcome
   * @param r the rule's R of a finished trade
   * @param points the rule's points of a finished trade
   * @return the statistics
   */
  static Stats stats(
      List<ReplayResult> results,
      Function<ReplayResult, Double> r,
      Function<ReplayResult, Double> points) {
    List<ReplayResult> traded = results.stream().filter(ReplayResult::traded).toList();
    double[] rs = traded.stream().mapToDouble(x -> r.apply(x)).toArray();
    int n = rs.length;
    int wins = (int) traded.stream().filter(x -> r.apply(x) > 0).count();
    double total = 0;
    for (double v : rs) {
      total += v;
    }
    Double mean = n == 0 ? null : round(total / n);
    Double low = null;
    Double high = null;
    if (n >= MIN_TRADES_FOR_RANGE) {
      double m = total / n;
      double ss = 0;
      for (double v : rs) {
        ss += (v - m) * (v - m);
      }
      double half = Z95 * Math.sqrt(ss / (n - 1)) / Math.sqrt(n);
      low = round(m - half);
      high = round(m + half);
    }
    Map<String, Double> bySymbol =
        traded.stream()
            .collect(
                Collectors.groupingBy(
                    ReplayResult::symbol,
                    TreeMap::new,
                    Collectors.summingDouble(x -> points.apply(x))));
    bySymbol.replaceAll((k, v) -> round(v));
    return new Stats(
        n, wins, n == 0 ? null : round(100.0 * wins / n), mean, low, high, round(total), bySymbol);
  }

  /**
   * Splits results by a key, by the plan rule.
   *
   * @param results results of one window
   * @param key the grouping
   * @return one line per group, sorted by key
   */
  public static List<Split> split(List<ReplayResult> results, Function<ReplayResult, String> key) {
    Map<String, List<ReplayResult>> groups =
        results.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    List<Split> lines = new ArrayList<>();
    groups.forEach((k, group) -> {
      Stats s = stats(group, ReplayResult::planR, ReplayResult::planPoints);
      lines.add(new Split(k, group.size(), s.trades(), s.winRatePct(), s.averageR(), s.totalR()));
    });
    return lines;
  }

  /**
   * The newest ideas for the detail table.
   *
   * @param results results of one window
   * @return at most {@link #IDEA_ROWS}, newest first
   */
  public static List<ReplayResult> newest(List<ReplayResult> results) {
    return results.stream()
        .sorted(Comparator.comparingLong(ReplayResult::ideaId).reversed())
        .limit(IDEA_ROWS)
        .toList();
  }

  /** Counts results with an outcome. */
  private static int count(List<ReplayResult> results, ReplayOutcome outcome) {
    return (int) results.stream().filter(r -> r.outcome() == outcome).count();
  }

  /** Rounds to two decimals. */
  private static double round(double v) {
    return Math.round(v * 100) / 100.0;
  }
}
