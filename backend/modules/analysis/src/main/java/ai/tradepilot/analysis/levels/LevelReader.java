package ai.tradepilot.analysis.levels;

import ai.tradepilot.analysis.levels.LevelHabits.Share;
import ai.tradepilot.common.domain.Candle;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoublePredicate;
import org.springframework.stereotype.Component;

/**
 * Reads support and resistance from 15 minute candles (ADR-0122). Hourly and 4 hour bars are built
 * from them, so every size covers exactly the same time.
 *
 * <p>Levels are hourly swing points (three hours each side) of the last ten days plus yesterday's
 * high and low. Every candle only sees levels, trends and averages finished before it opened;
 * reading the hour still in progress makes any level rule look far better than it is.
 *
 * <p>Pure logic, safe to call from many threads.
 */
@Component
public class LevelReader {

  /** Hours each side of a swing point. */
  static final int SWING_HOURS = 3;

  /** Hours a swing point stays a level. */
  static final int LEVEL_HOURS = 240;

  /** Levels closer than this many hourly ranges are one level. */
  static final double SAME_LEVEL = 0.3;

  /** Candles a level must be left alone before the next touch counts as a new test. */
  static final int QUIET_CANDLES = 16;

  /** Candles looked back for a poke or a break "just now" (two hours). */
  static final int RECENT_CANDLES = 8;

  /** Candles a test may take to be decided (24 hours). */
  static final int DECIDE_CANDLES = 96;

  /** Hours needed before anything is read, so the trend averages mean something. */
  static final int WARM_UP_HOURS = 100;

  private static final int LEVELS_PER_SIDE = 2;
  private static final int HOUR = 3600;

  /**
   * Counts how the instrument behaved at its levels.
   *
   * @param quarters closed 15 minute candles, oldest first
   * @return the habits; zero tests with too little history
   */
  public LevelHabits habits(List<Candle> quarters) {
    Chart chart = new Chart(quarters);
    List<Test> tests = chart.tests();
    int decided = 0;
    int[] with = new int[2];
    int[] against = new int[2];
    int[] weak = new int[2];
    int[] strong = new int[2];
    List<Double> pokes = new ArrayList<>();
    for (Test t : tests) {
      if (t.result != 0) {
        decided++;
        int[] group = t.trend > 0 ? with : t.trend < 0 ? against : null;
        if (group != null) {
          group[0]++;
          group[1] += t.result > 0 ? 1 : 0;
        }
        if (t.result < 0) {
          pokes.add(t.poke);
        }
      }
      if (t.cameBack != null) {
        int[] group = t.breakVolume < 1 ? weak : t.breakVolume >= 2 ? strong : null;
        if (group != null) {
          group[0]++;
          group[1] += t.cameBack ? 1 : 0;
        }
      }
    }
    Collections.sort(pokes);
    int days =
        quarters.isEmpty()
            ? 0
            : (int)
                Duration.between(quarters.getFirst().openTime(), quarters.getLast().closeTime())
                    .toDays();
    return new LevelHabits(
        days,
        decided,
        new Share(with[0], with[1]),
        new Share(against[0], against[1]),
        new Share(weak[0], weak[1]),
        new Share(strong[0], strong[1]),
        quantile(pokes, 0.5),
        quantile(pokes, 0.75));
  }

  /**
   * The nearest levels around the price, nearest first per side: resistance, then support.
   *
   * @param quarters closed 15 minute candles, oldest first (at least two weeks)
   * @param now the price now
   * @return at most four levels; empty with too little history
   */
  public List<LevelOutlook> around(List<Candle> quarters, double now) {
    Chart chart = new Chart(quarters);
    return chart.ready() ? chart.outlooks(now) : List.of();
  }

  /**
   * The average hourly range at the end of the candles, the yardstick of the habits.
   *
   * @param quarters closed 15 minute candles, oldest first
   * @return points, or 0 with too little history
   */
  public double hourlyRange(List<Candle> quarters) {
    Chart chart = new Chart(quarters);
    return chart.ready()
        ? chart.hours.atr[chart.hours.finishedBy(chart.time[chart.size - 1] + 900, HOUR, -1)]
        : 0;
  }

  /** The value at a quantile of a sorted list, 0 when empty. */
  private static double quantile(List<Double> sorted, double q) {
    return sorted.isEmpty() ? 0 : sorted.get((int) Math.floor(q * (sorted.size() - 1)));
  }

  /** One test of a level, with what happened after it. */
  private static final class Test {
    private final int at;
    private final double level;
    private final boolean fromBelow;
    private final int trend;

    /** 1 broke, -1 turned back, 0 undecided. */
    private int result;

    private double poke;
    private double breakVolume;
    private Boolean cameBack;

    private Test(int at, double level, boolean fromBelow, int trend) {
      this.at = at;
      this.level = level;
      this.fromBelow = fromBelow;
      this.trend = trend;
    }
  }

  /** Bars of a bigger size built from the 15 minute candles, with their averages. */
  private static final class Bars {
    private final long[] open;
    private final double[] high;
    private final double[] low;
    private final double[] close;
    private final double[] atr;
    private final double[] ema;
    private int count;

    /** Groups the candles by {@code seconds}; the ema runs over {@code period} bars. */
    private Bars(Chart c, int seconds, int period) {
      int n = c.size;
      open = new long[n];
      high = new double[n];
      low = new double[n];
      close = new double[n];
      for (int i = 0; i < n; i++) {
        long start = Math.floorDiv(c.time[i], seconds) * (long) seconds;
        if (count == 0 || open[count - 1] != start) {
          open[count] = start;
          high[count] = c.high[i];
          low[count] = c.low[i];
          count++;
        }
        int b = count - 1;
        high[b] = Math.max(high[b], c.high[i]);
        low[b] = Math.min(low[b], c.low[i]);
        close[b] = c.close[i];
      }
      atr = new double[count];
      ema = new double[count];
      double k = 2.0 / (period + 1);
      for (int b = 0; b < count; b++) {
        double before = b == 0 ? close[0] : close[b - 1];
        double range = Math.max(high[b], before) - Math.min(low[b], before);
        atr[b] = b == 0 ? range : atr[b - 1] + (range - atr[b - 1]) / 14;
        ema[b] = b == 0 ? close[0] : ema[b - 1] + (close[b] - ema[b - 1]) * k;
      }
    }

    /** Index of the last bar finished by {@code time}, starting the search at {@code from}. */
    private int finishedBy(long time, int seconds, int from) {
      int b = Math.max(from, -1);
      while (b + 1 < count && open[b + 1] + seconds <= time) {
        b++;
      }
      return b;
    }
  }

  /** The candles as arrays, with the rules that read them. */
  private static final class Chart {
    private final int size;
    private final long[] time;
    private final double[] high;
    private final double[] low;
    private final double[] close;
    private final double[] volume;
    private final Bars hours;
    private final Bars fours;

    private Chart(List<Candle> candles) {
      size = candles.size();
      time = new long[size];
      high = new double[size];
      low = new double[size];
      close = new double[size];
      volume = new double[size];
      for (int i = 0; i < size; i++) {
        Candle c = candles.get(i);
        time[i] = c.openTime().getEpochSecond();
        high[i] = c.high().doubleValue();
        low[i] = c.low().doubleValue();
        close[i] = c.close().doubleValue();
        volume[i] = c.volume().doubleValue();
      }
      hours = new Bars(this, HOUR, 50);
      fours = new Bars(this, 4 * HOUR, 30);
    }

    private boolean ready() {
      return hours.count > WARM_UP_HOURS;
    }

    /** Every level known when the hour {@code h} had finished, unmerged. */
    private List<Double> levels(int h) {
      List<Double> found = new ArrayList<>();
      for (int i = h - SWING_HOURS; i >= Math.max(SWING_HOURS, h - LEVEL_HOURS); i--) {
        boolean top = true;
        boolean bottom = true;
        for (int k = i - SWING_HOURS; k <= i + SWING_HOURS; k++) {
          top &= hours.high[k] <= hours.high[i];
          bottom &= hours.low[k] >= hours.low[i];
        }
        if (top) {
          found.add(hours.high[i]);
        }
        if (bottom) {
          found.add(hours.low[i]);
        }
      }
      return found;
    }

    /** Yesterday's high and low (UTC) for a moment, or {@code null} without that day. */
    private double[] yesterday(long at, int h) {
      LocalDate day = LocalDate.ofInstant(Instant.ofEpochSecond(at), ZoneOffset.UTC).minusDays(1);
      long from = day.atStartOfDay(ZoneOffset.UTC).toEpochSecond();
      double top = Double.NEGATIVE_INFINITY;
      double bottom = Double.POSITIVE_INFINITY;
      for (int b = h; b >= 0 && hours.open[b] >= from; b--) {
        if (hours.open[b] < from + 24L * HOUR) {
          top = Math.max(top, hours.high[b]);
          bottom = Math.min(bottom, hours.low[b]);
        }
      }
      return top > bottom ? new double[] {top, bottom} : null;
    }

    /** 1 when a break in that direction follows both bigger trends, -1 against both, else 0. */
    private int trend(boolean up, int h, int f) {
      if (h < 0 || f < 0) {
        return 0;
      }
      int hourly = (int) Math.signum(hours.close[h] - hours.ema[h]);
      int four = (int) Math.signum(fours.close[f] - fours.ema[f]);
      return hourly == four ? (up ? hourly : -hourly) : 0;
    }

    /** Volume of candle {@code i} against the 20 before it; 1 when unknown. */
    private double volumeRatio(int i) {
      double sum = 0;
      int from = Math.max(0, i - 20);
      for (int k = from; k < i; k++) {
        sum += volume[k];
      }
      return sum <= 0 ? 1 : volume[i] * (i - from) / sum;
    }

    /** Every test of a level in the history, with its outcome. */
    private List<Test> tests() {
      List<Test> tests = new ArrayList<>();
      if (!ready()) {
        return tests;
      }
      // Last touch per level zone and side; touches keep refreshing it, so a level price sits on
      // is one long test.
      java.util.Map<String, Integer> touched = new java.util.HashMap<>();
      int h = -1;
      int f = -1;
      int levelsAt = -1;
      List<Double> levels = List.of();
      for (int i = 1; i < size; i++) {
        h = hours.finishedBy(time[i], HOUR, h);
        f = fours.finishedBy(time[i], 4 * HOUR, f);
        if (h < WARM_UP_HOURS) {
          continue;
        }
        if (h != levelsAt) {
          levelsAt = h;
          levels = levels(h);
          double[] day = yesterday(time[i], h);
          if (day != null) {
            levels.add(day[0]);
            levels.add(day[1]);
          }
        }
        for (boolean up : new boolean[] {true, false}) {
          double level = firstCrossed(levels, i, up);
          if (Double.isNaN(level)) {
            continue;
          }
          String zone = up + ":" + Math.round(level / (hours.atr[h] * 0.5));
          Integer before = touched.put(zone, i);
          if (before == null || i - before >= QUIET_CANDLES) {
            tests.add(outcome(new Test(i, level, up, trend(up, h, f)), hours.atr[h]));
          }
        }
      }
      return tests;
    }

    /** The level nearest the last close that candle {@code i} reached on that side, or NaN. */
    private double firstCrossed(List<Double> levels, int i, boolean up) {
      double best = Double.NaN;
      double from = close[i - 1];
      for (double l : levels) {
        boolean reached = up ? l > from && high[i] >= l : l < from && low[i] <= l;
        if (reached && (Double.isNaN(best) || Math.abs(l - from) < Math.abs(best - from))) {
          best = l;
        }
      }
      return best;
    }

    /** Works out what happened after a test: turned back or broke, how deep, and if it returned. */
    private Test outcome(Test t, double range) {
      int sign = t.fromBelow ? 1 : -1;
      double deepest = 0;
      for (int k = t.at; k < Math.min(size, t.at + DECIDE_CANDLES); k++) {
        double beyond = ((t.fromBelow ? high[k] : low[k]) - t.level) * sign;
        double back = (t.level - (t.fromBelow ? low[k] : high[k])) * sign;
        // The candle that reaches the level came from the other side, so its far end says nothing.
        boolean turned = k > t.at && back >= range;
        if (beyond >= range) {
          t.result = turned ? 0 : 1; // both in one candle: the order is unknown
          break;
        }
        deepest = Math.max(deepest, beyond);
        if (turned) {
          t.result = -1;
          t.poke = Math.max(0, deepest) / range;
          break;
        }
      }
      for (int k = t.at; k < Math.min(size, t.at + RECENT_CANDLES); k++) {
        if ((close[k] - t.level) * sign > 0) {
          if (k + QUIET_CANDLES < size) {
            t.breakVolume = volumeRatio(k);
            t.cameBack = false;
            for (int m = k + 1; m <= k + QUIET_CANDLES; m++) {
              t.cameBack |= ((t.fromBelow ? low[m] : high[m]) - t.level) * sign <= 0;
            }
          }
          break;
        }
      }
      return t;
    }

    /** The nearest levels each side of the price, with their state now. */
    private List<LevelOutlook> outlooks(double now) {
      long end = time[size - 1] + 900;
      int h = hours.finishedBy(end, HOUR, -1);
      int f = fours.finishedBy(end, 4 * HOUR, -1);
      double range = hours.atr[h];
      double[] day = yesterday(end, h);
      List<Double> merged = new ArrayList<>();
      List<Double> all = new ArrayList<>();
      if (day != null) {
        all.add(day[0]);
        all.add(day[1]);
      }
      all.addAll(levels(h));
      for (double l : all) {
        if (merged.stream().noneMatch(m -> Math.abs(m - l) < SAME_LEVEL * range)) {
          merged.add(l);
        }
      }
      merged.sort(Comparator.naturalOrder());
      List<Test> past = tests();
      List<LevelOutlook> out = new ArrayList<>();
      nearest(merged, now, l -> l >= now)
          .forEach(l -> out.add(outlook(l, now, merged, day, past, range, h, f)));
      nearest(merged, now, l -> l < now)
          .forEach(l -> out.add(outlook(l, now, merged, day, past, range, h, f)));
      return List.copyOf(out);
    }

    /** The nearest levels on one side. */
    private static List<Double> nearest(List<Double> levels, double now, DoublePredicate side) {
      return levels.stream()
          .filter(side::test)
          .sorted(Comparator.comparingDouble(l -> Math.abs(l - now)))
          .limit(LEVELS_PER_SIDE)
          .toList();
    }

    /** One level's facts. */
    private LevelOutlook outlook(
        double level,
        double now,
        List<Double> levels,
        double[] day,
        List<Test> past,
        double range,
        int h,
        int f) {
      int first = Math.max(1, size - RECENT_CANDLES);
      boolean above = level >= now;
      int crossed = -1;
      for (int k = first; k < size; k++) {
        // Price now sits on the far side of a level it closed through: the break is still open.
        if (above
            ? close[k - 1] >= level && close[k] < level
            : close[k - 1] <= level && close[k] > level) {
          crossed = k;
        }
      }
      // A break is only a break when price came from the other side; coming back after a short
      // visit beyond the level is a poke.
      boolean cameFromOther = above ? close[first - 1] > level : close[first - 1] < level;
      LevelState state;
      double ratio = 0;
      boolean fromBelow;
      if (crossed >= 0 && cameFromOther) {
        state = LevelState.JUST_BROKEN;
        fromBelow = !above;
        ratio = volumeRatio(crossed);
      } else {
        fromBelow = above;
        int poked = -1;
        for (int k = first; k < size; k++) {
          double beyond = above ? high[k] - level : level - low[k];
          if (beyond > 0
              && (poked < 0 || beyond > (above ? high[poked] - level : level - low[poked]))) {
            poked = k;
          }
        }
        if (poked >= 0) {
          state = LevelState.POKED_BACK;
          ratio = volumeRatio(poked);
        } else {
          state =
              Math.abs(level - now) <= SAME_LEVEL * range ? LevelState.TESTING : LevelState.AHEAD;
        }
      }
      int tests = 0;
      int held = 0;
      long since = time[size - 1] - LEVEL_HOURS * (long) HOUR;
      for (Test t : past) {
        if (t.result != 0
            && t.fromBelow == fromBelow
            && time[t.at] >= since
            && Math.abs(t.level - level) < SAME_LEVEL * range) {
          tests++;
          held += t.result < 0 ? 1 : 0;
        }
      }
      boolean previousDay = day != null && (fromBelow ? level == day[0] : level == day[1]);
      return new LevelOutlook(
          level,
          fromBelow,
          previousDay,
          state,
          tests,
          held,
          ratio,
          next(levels, level, fromBelow, range),
          next(levels, level, !fromBelow, range),
          trend(fromBelow, h, f));
    }

    /** The next level at least half an hourly range away on one side, or 0. */
    private static double next(List<Double> levels, double level, boolean up, double range) {
      return levels.stream()
          .filter(l -> (up ? l - level : level - l) >= 0.5 * range)
          .min(Comparator.comparingDouble(l -> Math.abs(l - level)))
          .orElse(0.0);
    }
  }
}
