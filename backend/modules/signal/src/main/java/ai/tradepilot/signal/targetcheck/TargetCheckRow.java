package ai.tradepilot.signal.targetcheck;

import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Totals for one group of replayed setups: trend setups on one candle size, or the real signals.
 *
 * @param timeframe candle size of the setups; {@code null} for real signals of mixed sizes
 * @param setups setups replayed (filled trades for real signals)
 * @param reachedTarget reached the point target before the stop
 * @param stoppedFirst hit the stop first
 * @param timedOut reached neither within the holding time
 * @param notFilled real signals whose entry price was never touched
 * @param hitRatePct {@code reachedTarget / setups} in percent; {@code null} without setups
 * @param averageResultPoints average points per setup before fees; {@code null} without setups
 * @param medianStopPoints typical distance to the stop-loss in points
 * @param medianMinutesToTarget typical time to the target; {@code null} if never reached
 * @param t1HitRatePct how often the code's own first target (1R) came before the stop
 * @param medianT1Points typical distance to the code's first target in points
 */
public record TargetCheckRow(
    Timeframe timeframe,
    int setups,
    int reachedTarget,
    int stoppedFirst,
    int timedOut,
    int notFilled,
    BigDecimal hitRatePct,
    BigDecimal averageResultPoints,
    BigDecimal medianStopPoints,
    Long medianMinutesToTarget,
    BigDecimal t1HitRatePct,
    BigDecimal medianT1Points) {

  /**
   * Adds up replay results.
   *
   * @param timeframe candle size, or {@code null} for mixed
   * @param results one per setup, including not-filled real signals
   * @return the totals
   */
  static TargetCheckRow of(Timeframe timeframe, List<ReplayResult> results) {
    List<ReplayResult> traded =
        results.stream().filter(r -> r.outcome() != TargetOutcome.NOT_FILLED).toList();
    int n = traded.size();
    int target = count(traded, TargetOutcome.TARGET);
    int stop = count(traded, TargetOutcome.STOP);
    int timedOut = count(traded, TargetOutcome.TIMED_OUT);
    int t1 = (int) traded.stream().filter(ReplayResult::t1First).count();
    BigDecimal total =
        traded.stream().map(ReplayResult::resultPoints).reduce(BigDecimal.ZERO, BigDecimal::add);
    Long minutes =
        median(
            traded.stream()
                .map(ReplayResult::timeToTarget)
                .filter(Objects::nonNull)
                .map(d -> BigDecimal.valueOf(d.toMinutes()))
                .toList());
    return new TargetCheckRow(
        timeframe,
        n,
        target,
        stop,
        timedOut,
        results.size() - n,
        n == 0 ? null : pct(target, n),
        n == 0 ? null : total.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP),
        medianOf(traded.stream().map(ReplayResult::stopPoints).toList()),
        minutes,
        n == 0 ? null : pct(t1, n),
        medianOf(traded.stream().map(ReplayResult::t1Points).toList()));
  }

  /**
   * Returns totals for no setups, for example a period without real signals.
   *
   * @return an empty row of mixed candle sizes
   */
  public static TargetCheckRow empty() {
    return of(null, List.of());
  }

  private static int count(List<ReplayResult> results, TargetOutcome outcome) {
    return (int) results.stream().filter(r -> r.outcome() == outcome).count();
  }

  private static BigDecimal pct(int part, int whole) {
    return BigDecimal.valueOf(part * 100L)
        .divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
  }

  /** Median rounded to 2 decimals, or {@code null} for an empty list. */
  private static BigDecimal medianOf(List<BigDecimal> values) {
    if (values.isEmpty()) {
      return null;
    }
    List<BigDecimal> sorted = values.stream().sorted(Comparator.naturalOrder()).toList();
    int mid = sorted.size() / 2;
    BigDecimal median =
        sorted.size() % 2 == 1
            ? sorted.get(mid)
            : sorted.get(mid - 1).add(sorted.get(mid)).divide(BigDecimal.TWO, RoundingMode.HALF_UP);
    return median.setScale(2, RoundingMode.HALF_UP);
  }

  /** Median as whole minutes, or {@code null} for an empty list. */
  private static Long median(List<BigDecimal> values) {
    BigDecimal m = medianOf(values);
    return m == null ? null : m.setScale(0, RoundingMode.HALF_UP).longValueExact();
  }
}
