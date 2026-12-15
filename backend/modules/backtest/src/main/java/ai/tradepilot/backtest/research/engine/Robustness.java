package ai.tradepilot.backtest.research.engine;

import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Statistics that say how far a replay's numbers can be trusted (ADR-0067). A handful of good
 * trades can come from luck; these numbers ask "if the same kind of trades came in another order,
 * or a slightly different set of them, would it still make money, and how deep could it fall?".
 *
 * <p>Random draws use a fixed seed, so the same trades always give the same numbers.
 */
public final class Robustness {

  /** Resamples per estimate: enough for steady percentiles, cheap for a few hundred trades. */
  static final int SAMPLES = 1000;

  private static final long SEED = 0x7AD3_9117L;

  private Robustness() {}

  /**
   * Bootstrap of the mean result: draws the trades with replacement {@value #SAMPLES} times.
   *
   * @param r results in R
   * @return the share of draws with a positive mean (0-100) and the 5th percentile of the mean
   */
  public static Edge edge(double[] r) {
    if (r.length == 0) {
      return new Edge(0, 0);
    }
    SplittableRandom random = new SplittableRandom(SEED);
    double[] means = new double[SAMPLES];
    int positive = 0;
    for (int s = 0; s < SAMPLES; s++) {
      double sum = 0;
      for (int k = 0; k < r.length; k++) {
        sum += r[random.nextInt(r.length)];
      }
      means[s] = sum / r.length;
      positive += means[s] > 0 ? 1 : 0;
    }
    Arrays.sort(means);
    return new Edge(100.0 * positive / SAMPLES, means[(int) (SAMPLES * 0.05)]);
  }

  /**
   * Monte Carlo of the drawdown: shuffles the order of the trades {@value #SAMPLES} times and
   * returns the 95th percentile of the largest fall from a peak, in R. One replay's order is just
   * one of many that the same trades could have come in; this is the fall to be ready for.
   *
   * @param r results in R
   * @return the likely worst drawdown, R (positive)
   */
  public static double worstLikelyDrawdown(double[] r) {
    if (r.length == 0) {
      return 0;
    }
    SplittableRandom random = new SplittableRandom(SEED);
    double[] copy = r.clone();
    double[] dd = new double[SAMPLES];
    for (int s = 0; s < SAMPLES; s++) {
      for (int i = copy.length - 1; i > 0; i--) {
        int j = random.nextInt(i + 1);
        double t = copy[i];
        copy[i] = copy[j];
        copy[j] = t;
      }
      double total = 0;
      double peak = 0;
      double worst = 0;
      for (double v : copy) {
        total += v;
        peak = Math.max(peak, total);
        worst = Math.max(worst, peak - total);
      }
      dd[s] = worst;
    }
    Arrays.sort(dd);
    return dd[(int) (SAMPLES * 0.95)];
  }

  /**
   * The results of trades entered in {@code [fromEpoch, toEpoch)}.
   *
   * @param trades trades
   * @param fromEpoch start, epoch seconds
   * @param toEpoch end, epoch seconds
   * @return results in R, oldest first
   */
  public static double[] results(List<SimulatedTrade> trades, long fromEpoch, long toEpoch) {
    return trades.stream()
        .filter(t -> t.entryTime() >= fromEpoch && t.entryTime() < toEpoch)
        .mapToDouble(SimulatedTrade::r)
        .toArray();
  }

  /**
   * Mean cost of trades entered in {@code [fromEpoch, toEpoch)}, in R.
   *
   * @param trades trades
   * @param fromEpoch start, epoch seconds
   * @param toEpoch end, epoch seconds
   * @return mean cost, R; zero without trades
   */
  public static double meanCost(List<SimulatedTrade> trades, long fromEpoch, long toEpoch) {
    return trades.stream()
        .filter(t -> t.entryTime() >= fromEpoch && t.entryTime() < toEpoch)
        .mapToDouble(SimulatedTrade::costR)
        .average()
        .orElse(0);
  }

  /**
   * How sure a bootstrap is that an edge is real.
   *
   * @param confidencePct share of resamples with a positive mean, 0-100
   * @param lowAvgR 5th percentile of the mean result, R: a cautious estimate of the edge
   */
  public record Edge(double confidencePct, double lowAvgR) {}
}
