package ai.tradepilot.journal.owntrades;

import ai.tradepilot.journal.owntrades.OwnTradesReport.Finding;
import ai.tradepilot.journal.owntrades.OwnTradesReport.Habit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Function;

/**
 * Checks the trades for habits that cost traders money, with fixed rules and no AI.
 *
 * <p>A habit is only called costly when the trades that show it lost money together <b>and</b> did
 * clearly worse on average than the others; the report also says when such a gap could be chance.
 * Trading soon after a loss, for example, is a well-known mistake, but if this trader did no worse
 * with it, the report says so. One trade can show several habits, so the costs overlap and must not
 * be added up.
 */
final class HabitFinder {

  /** "Soon after a loss" means within this time. */
  static final Duration QUICK = Duration.ofMinutes(15);

  /** "Clearly larger" means at least this many times the value of the trade before. */
  static final BigDecimal BIGGER = new BigDecimal("1.25");

  /** Trades opened after this many losses on the same day are marked. */
  static final int LOSSES_IN_A_DAY = 3;

  /** Trades after this many on the same day are marked. */
  static final int TRADES_IN_A_DAY = 5;

  /** Fewer trades than this on either side of a comparison say nothing. */
  static final int ENOUGH = 5;

  /** "Clearly worse" means the average is lower by at least this share of the others' average. */
  private static final double CLEARLY_WORSE = 0.25;

  /** A gap of at least this many standard errors is rarely luck (about 1 in 20). */
  private static final double RARELY_LUCK = 2;

  private HabitFinder() {}

  /**
   * Finds the habits each trade shows.
   *
   * @param trades finished trades by opening time
   * @return one set per trade, in the same order
   */
  static List<Set<HabitKey>> mark(List<OwnTrade> trades) {
    List<Set<HabitKey>> marks = new ArrayList<>();
    PriorityQueue<OwnTrade> running = new PriorityQueue<>(Comparator.comparing(OwnTrade::closedAt));
    Map<LocalDate, Integer> opened = new HashMap<>();
    Map<LocalDate, Integer> losses = new HashMap<>();
    OwnTrade previous = null;
    for (OwnTrade trade : trades) {
      // Only what had already ended could influence this decision.
      while (!running.isEmpty() && !running.peek().closedAt().isAfter(trade.openedAt())) {
        previous = running.poll();
        if (!previous.win()) {
          losses.merge(IndianTime.day(previous.closedAt()), 1, Integer::sum);
        }
      }
      LocalDate day = IndianTime.day(trade.openedAt());
      Set<HabitKey> marked = EnumSet.noneOf(HabitKey.class);
      if (trade.liquidated()) {
        marked.add(HabitKey.LIQUIDATED);
      }
      if (Boolean.FALSE.equals(trade.stopSeen())) {
        marked.add(HabitKey.NO_STOP);
      }
      if (trade.addedWhileLosing()) {
        marked.add(HabitKey.ADDED_WHILE_LOSING);
      }
      if (previous != null && !previous.win()) {
        if (Duration.between(previous.closedAt(), trade.openedAt()).compareTo(QUICK) <= 0) {
          marked.add(HabitKey.QUICK_RETURN);
        }
        if (trade.largestValue().compareTo(previous.largestValue().multiply(BIGGER)) >= 0) {
          marked.add(HabitKey.BIGGER_AFTER_LOSS);
        }
      }
      if (losses.getOrDefault(day, 0) >= LOSSES_IN_A_DAY) {
        marked.add(HabitKey.AFTER_LOSSES);
      }
      if (opened.merge(day, 1, Integer::sum) > TRADES_IN_A_DAY) {
        marked.add(HabitKey.MANY_TRADES);
      }
      marks.add(marked);
      running.add(trade);
    }
    return marks;
  }

  /**
   * Judges every habit.
   *
   * @param trades finished trades by opening time; at least one
   * @param marks what {@link #mark} found
   * @return every habit, costliest first
   */
  static List<Habit> judge(List<OwnTrade> trades, List<Set<HabitKey>> marks) {
    List<Habit> habits = new ArrayList<>();
    for (HabitKey key : HabitKey.values()) {
      habits.add(
          switch (key) {
            case FEES -> fees(trades);
            case BIG_LOSSES -> bigLosses(trades);
            case NO_STOP -> compare(key, trades, marks, OwnTrade::stopSeen);
            default -> compare(key, trades, marks, t -> true);
          });
    }
    habits.sort(Comparator.comparing(Habit::cost).reversed().thenComparing(Habit::finding));
    return habits;
  }

  /** Fees are a habit when they took more than a fifth of what the winning trades made. */
  private static Habit fees(List<OwnTrade> trades) {
    BigDecimal fees = sum(trades.stream().map(OwnTrade::fees).toList());
    BigDecimal won = sum(trades.stream().map(OwnTrade::gross).filter(g -> g.signum() > 0).toList());
    boolean costly = fees.multiply(BigDecimal.valueOf(5)).compareTo(won) > 0;
    return new Habit(
        HabitKey.FEES,
        costly ? Finding.COSTLY : Finding.FINE,
        trades.size(),
        costly ? cents(fees) : BigDecimal.ZERO,
        average(fees.negate(), trades.size()),
        null,
        false);
  }

  /** How much less would have been lost if no loss had been larger than the average win. */
  private static Habit bigLosses(List<OwnTrade> trades) {
    List<BigDecimal> wins = trades.stream().filter(OwnTrade::win).map(OwnTrade::net).toList();
    List<BigDecimal> losses = trades.stream().filter(t -> !t.win()).map(OwnTrade::net).toList();
    if (wins.size() < ENOUGH || losses.size() < ENOUGH) {
      return new Habit(
          HabitKey.BIG_LOSSES, Finding.TOO_FEW, losses.size(), BigDecimal.ZERO, null, null, false);
    }
    BigDecimal averageWin = average(sum(wins), wins.size());
    List<BigDecimal> excess =
        losses.stream()
            .map(loss -> loss.negate().subtract(averageWin))
            .filter(e -> e.signum() > 0)
            .toList();
    BigDecimal averageLoss = average(sum(losses), losses.size());
    boolean costly = averageLoss.negate().compareTo(averageWin) > 0;
    return new Habit(
        HabitKey.BIG_LOSSES,
        costly ? Finding.COSTLY : Finding.FINE,
        excess.size(),
        costly ? cents(sum(excess)) : BigDecimal.ZERO,
        averageLoss,
        averageWin,
        false);
  }

  /** Compares the trades that show a habit with those that do not. */
  private static Habit compare(
      HabitKey key,
      List<OwnTrade> trades,
      List<Set<HabitKey>> marks,
      Function<OwnTrade, Boolean> known) {
    List<BigDecimal> with = new ArrayList<>();
    List<BigDecimal> without = new ArrayList<>();
    for (int i = 0; i < trades.size(); i++) {
      if (known.apply(trades.get(i)) != null) {
        (marks.get(i).contains(key) ? with : without).add(trades.get(i).net());
      }
    }
    BigDecimal total = sum(with);
    BigDecimal average = average(total, with.size());
    BigDecimal others = average(sum(without), without.size());
    Finding finding;
    boolean couldBeChance = false;
    if (with.isEmpty() && without.isEmpty()) {
      finding = Finding.NOT_CHECKED;
    } else if (with.isEmpty()) {
      finding = Finding.FINE;
    } else if (key == HabitKey.LIQUIDATED && total.signum() < 0) {
      // Being closed by force is never a plan, so one is enough and nothing is compared.
      finding = Finding.COSTLY;
    } else if (with.size() < ENOUGH || without.size() < ENOUGH) {
      finding = Finding.TOO_FEW;
    } else {
      finding =
          total.signum() < 0 && isClearlyWorse(average, others) ? Finding.COSTLY : Finding.FINE;
      couldBeChance = finding == Finding.COSTLY && standardErrors(with, without) < RARELY_LUCK;
    }
    BigDecimal cost = finding == Finding.COSTLY ? cents(total.negate()) : BigDecimal.ZERO;
    return new Habit(key, finding, with.size(), cost, average, others, couldBeChance);
  }

  /** Whether an average is below the others' by more than a rounding-sized gap. */
  private static boolean isClearlyWorse(BigDecimal average, BigDecimal others) {
    double gap = others.subtract(average).doubleValue();
    return gap > 0 && gap >= CLEARLY_WORSE * Math.abs(others.doubleValue());
  }

  /**
   * How far apart two averages are, measured in the usual spread of such a gap (Welch's t). Results
   * of single trades differ so much that a gap of a few dollars means little for a few trades.
   */
  private static double standardErrors(List<BigDecimal> some, List<BigDecimal> others) {
    double[] a = some.stream().mapToDouble(BigDecimal::doubleValue).toArray();
    double[] b = others.stream().mapToDouble(BigDecimal::doubleValue).toArray();
    double spread = Math.sqrt(variance(a) / a.length + variance(b) / b.length);
    return spread == 0 ? Double.POSITIVE_INFINITY : Math.abs(mean(a) - mean(b)) / spread;
  }

  /** The average of some values. */
  private static double mean(double[] values) {
    return Arrays.stream(values).average().orElse(0);
  }

  /** Sample variance; the caller makes sure there are at least two values. */
  private static double variance(double[] values) {
    double mean = mean(values);
    return Arrays.stream(values).map(v -> (v - mean) * (v - mean)).sum() / (values.length - 1);
  }

  /** Adds amounts up. */
  static BigDecimal sum(List<BigDecimal> values) {
    return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  /** An average in cents, or {@code null} for no trades. */
  static BigDecimal average(BigDecimal total, int count) {
    return count == 0 ? null : total.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
  }

  /** Rounds to cents. */
  static BigDecimal cents(BigDecimal value) {
    return value.setScale(2, RoundingMode.HALF_UP);
  }
}
