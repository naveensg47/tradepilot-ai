package ai.tradepilot.backtest.research.engine;

import java.util.Arrays;

/**
 * Funding of a perpetual future over time (ADR-0067). Every {@code intervalSeconds} (8 hours on
 * Delta, at 00:00, 08:00 and 16:00 UTC) holders of a position settle funding: with a positive rate
 * longs pay shorts, with a negative rate shorts pay longs. A replay that ignores funding flatters
 * strategies that hold for hours.
 *
 * <p>Built either from the exchange's real funding history (a step function: each observed rate
 * holds until the next one), or, when there is none, from one fallback rate that is always charged,
 * whichever side the trade is on, so a missing history never makes a strategy look better.
 */
public final class FundingRates {

  /** No funding at all, for tests and spot-like instruments. */
  public static final FundingRates NONE = new FundingRates(new long[0], new double[0], 0, 28_800);

  private final double extraShare;

  private final long[] times;
  private final double[] rates;
  private final double fallbackRate;
  private final long intervalSeconds;

  /**
   * @param times observation times, epoch seconds, oldest first
   * @param rates rate per settlement as a fraction of notional (0.0001 = 0.01%), one per time
   * @param fallbackRate rate charged to both sides when no observation covers a settlement
   * @param intervalSeconds time between settlements
   */
  public FundingRates(long[] times, double[] rates, double fallbackRate, long intervalSeconds) {
    this(times, rates, fallbackRate, intervalSeconds, 0);
  }

  private FundingRates(
      long[] times, double[] rates, double fallbackRate, long intervalSeconds, double extraShare) {
    if (times.length != rates.length) {
      throw new IllegalArgumentException("One rate per time is required");
    }
    if (intervalSeconds < 60 || fallbackRate < 0) {
      throw new IllegalArgumentException("Invalid funding settings");
    }
    for (int i = 1; i < times.length; i++) {
      if (times[i] < times[i - 1]) {
        throw new IllegalArgumentException("Funding times must be oldest first");
      }
    }
    this.times = times.clone();
    this.rates = rates.clone();
    this.fallbackRate = fallbackRate;
    this.intervalSeconds = intervalSeconds;
    this.extraShare = extraShare;
  }

  /**
   * Only a fallback rate, charged to both sides at every settlement.
   *
   * @param rate rate per settlement, fraction of notional
   * @param intervalSeconds time between settlements
   * @return funding without history
   */
  public static FundingRates flat(double rate, long intervalSeconds) {
    return new FundingRates(new long[0], new double[0], rate, intervalSeconds);
  }

  /** Returns {@code true} when real funding history is behind these rates. */
  public boolean hasHistory() {
    return times.length > 0;
  }

  /**
   * Funding a trade pays while open, in price points per unit (negative when it received funding).
   *
   * @param direction {@code +1} long, {@code -1} short
   * @param entryTime entry, epoch seconds
   * @param exitTime exit, epoch seconds
   * @param price notional price per unit (the entry)
   * @return points paid
   */
  public double paid(int direction, long entryTime, long exitTime, double price) {
    double total = 0;
    long first = (Math.floorDiv(entryTime, intervalSeconds) + 1) * intervalSeconds;
    for (long t = first; t <= exitTime; t += intervalSeconds) {
      int i = Arrays.binarySearch(times, t);
      i = i >= 0 ? i : -i - 2;
      boolean covered = i >= 0 && t - times[i] <= 2 * intervalSeconds;
      total +=
          covered
              ? (direction * rates[i] + extraShare * Math.abs(rates[i])) * price
              : fallbackRate * (1 + extraShare) * price;
    }
    return total;
  }

  /**
   * The same funding with an extra charge of {@code factor - 1} times each rate's size at every
   * settlement, for stress tests.
   *
   * @param factor at least 1
   * @return stressed funding
   */
  FundingRates stressed(double factor) {
    // Every settlement also costs (factor - 1) times its rate's size, whichever side the trade is
    // on, so a stressed replay never earns more funding than a plain one.
    return new FundingRates(times, rates, fallbackRate, intervalSeconds, extraShare + factor - 1);
  }
}
