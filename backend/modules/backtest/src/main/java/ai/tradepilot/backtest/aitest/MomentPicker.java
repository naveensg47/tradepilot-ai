package ai.tradepilot.backtest.aitest;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Draws random past moments (ADR-0137): one from each of equally long slices of the period, so a
 * test covers calm and wild weeks alike, and never two close together, so their forecasts do not
 * overlap. Random on purpose: moments picked by eye would flatter or hurt the AI. Pure logic.
 */
final class MomentPicker {

  /** Live reads happen on quarter hours, so past ones do too. */
  static final Duration STEP = Duration.ofMinutes(15);

  private static final int TRIES = 60;

  /** Static functions only. */
  private MomentPicker() {}

  /**
   * Draws moments.
   *
   * @param from start of the period
   * @param to end of the period
   * @param count how many are wanted
   * @param gap smallest time between two moments
   * @param used moments asked about before; new ones keep the gap to them too
   * @param open whether the autopilot could have traded at a moment
   * @param random source of chance
   * @return the moments, oldest first; fewer when the period is too full
   */
  static List<Instant> pick(
      Instant from,
      Instant to,
      int count,
      Duration gap,
      Collection<Instant> used,
      Predicate<Instant> open,
      Random random) {
    long step = STEP.toSeconds();
    long first = Math.ceilDiv(from.getEpochSecond(), step);
    long last = Math.floorDiv(to.getEpochSecond(), step);
    TreeSet<Instant> taken = new TreeSet<>(used);
    List<Instant> picked = new ArrayList<>();
    if (count < 1 || last <= first) {
      return picked;
    }
    double slice = (last - first) / (double) count;
    int missing = 0;
    for (int i = 0; i < count; i++) {
      long low = first + (long) (i * slice);
      long high = Math.max(low + 1, first + (long) ((i + 1) * slice));
      Instant moment = draw(low, high, gap, taken, open, random);
      if (moment == null) {
        missing++;
      } else {
        picked.add(moment);
      }
    }
    // A slice inside a closed weekend or a full stretch gives nothing; look anywhere instead.
    for (int i = 0; i < missing; i++) {
      Instant moment = draw(first, last, gap, taken, open, random);
      if (moment != null) {
        picked.add(moment);
      }
    }
    picked.sort(null);
    return picked;
  }

  /** Tries random steps in a range until one is open and far enough from the others. */
  private static Instant draw(
      long low,
      long high,
      Duration gap,
      TreeSet<Instant> taken,
      Predicate<Instant> open,
      Random random) {
    for (int i = 0; i < TRIES; i++) {
      Instant moment = Instant.ofEpochSecond(random.nextLong(low, high) * STEP.toSeconds());
      Instant before = taken.floor(moment);
      Instant after = taken.ceiling(moment);
      boolean free =
          (before == null || Duration.between(before, moment).compareTo(gap) >= 0)
              && (after == null || Duration.between(moment, after).compareTo(gap) >= 0);
      if (free && open.test(moment)) {
        taken.add(moment);
        return moment;
      }
    }
    return null;
  }
}
