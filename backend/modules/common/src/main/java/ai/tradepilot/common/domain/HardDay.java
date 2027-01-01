package ai.tradepilot.common.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * A past day on which a market moved far, for the worst-day test (ADR-0204).
 *
 * @param day the day
 * @param movePct change from the day before's last price to this day's, in percent
 * @param rangePct way from the lowest to the highest price, the day before's last price included,
 *     in percent of that price
 * @param story what happened, or {@code null} when it is not known for sure
 */
public record HardDay(LocalDate day, double movePct, double rangePct, String story) {

  /**
   * Measures a day.
   *
   * @param day the day
   * @param before last price of the day before
   * @param high highest price
   * @param low lowest price
   * @param close last price
   * @param story what happened, or {@code null}
   * @return the day
   */
  public static HardDay of(
      LocalDate day, double before, double high, double low, double close, String story) {
    return new HardDay(
        day,
        (close / before - 1) * 100,
        (Math.max(high, before) - Math.min(low, before)) / before * 100,
        story);
  }

  /**
   * The days with the widest range.
   *
   * @param days any days
   * @param most how many at most
   * @return the hardest first
   */
  public static List<HardDay> hardest(List<HardDay> days, int most) {
    return days.stream()
        .sorted(Comparator.comparingDouble(HardDay::rangePct).reversed())
        .limit(most)
        .toList();
  }
}
