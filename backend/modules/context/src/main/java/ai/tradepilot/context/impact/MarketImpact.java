package ai.tradepilot.context.impact;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * What one kind of news did to one market in the past, all moves in percent.
 *
 * @param symbol the market
 * @param count releases measured
 * @param first15 typical (median) furthest move in the first 15 minutes
 * @param hour typical (median) furthest move in the first hour
 * @param normalHour the same on ordinary days at the same time of day
 * @param strongHour one release in five moved at least this far in the first hour
 * @param largest the release that moved furthest in the first hour
 * @param upAfterHour how many releases stood higher an hour later
 * @param level how much that is, against an ordinary day
 */
public record MarketImpact(
    String symbol,
    int count,
    double first15,
    double hour,
    double normalHour,
    double strongHour,
    PastRelease largest,
    int upAfterHour,
    ImpactLevel level) {

  /**
   * Sums up the releases of one kind in one market.
   *
   * @param symbol the market
   * @param releases its past releases, at least one
   * @param normal15 the ordinary first 15 minutes at that time of day
   * @param normal60 the ordinary first hour at that time of day
   * @return the summary
   */
  static MarketImpact of(
      String symbol, List<PastRelease> releases, double normal15, double normal60) {
    double first15 = quantile(releases.stream().mapToDouble(PastRelease::max15).toArray(), 0.5);
    double[] hours = releases.stream().mapToDouble(PastRelease::max60).toArray();
    double hour = quantile(hours, 0.5);
    return new MarketImpact(
        symbol,
        releases.size(),
        first15,
        hour,
        normal60,
        quantile(hours, 0.8),
        releases.stream().max(Comparator.comparingDouble(PastRelease::max60)).orElseThrow(),
        (int) releases.stream().filter(r -> r.end60() > 0).count(),
        ImpactLevel.of(first15 / normal15, hour / normal60));
  }

  /** The value below which the given share of the numbers lies, interpolated between two. */
  private static double quantile(double[] values, double share) {
    double[] sorted = values.clone();
    Arrays.sort(sorted);
    double at = share * (sorted.length - 1);
    int low = (int) at;
    int high = Math.min(low + 1, sorted.length - 1);
    return sorted[low] + (at - low) * (sorted[high] - sorted[low]);
  }
}
