package ai.tradepilot.journal.owntrades;

import static ai.tradepilot.journal.owntrades.HabitFinder.average;
import static ai.tradepilot.journal.owntrades.HabitFinder.cents;
import static ai.tradepilot.journal.owntrades.HabitFinder.sum;

import ai.tradepilot.journal.owntrades.OwnTradesReport.GroupLine;
import ai.tradepilot.journal.owntrades.OwnTradesReport.Split;
import ai.tradepilot.journal.owntrades.OwnTradesReport.Totals;
import ai.tradepilot.journal.owntrades.OwnTradesReport.TradeLine;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds the report from the uploaded files. Pure: the same files always give the same report. */
final class OwnTradesAnalyser {

  /** Upper ends of the "time held" groups in minutes; the last group is everything longer. */
  private static final int[] HELD_MINUTES = {5, 15, 60, 240, 1440};

  /** Upper ends of the "times your balance" groups; the last group is everything larger. */
  private static final int[] TIMES_BALANCE = {5, 10, 25, 50, 100};

  private OwnTradesAnalyser() {}

  /**
   * Analyses the files.
   *
   * @param files kinds of file the history comes from
   * @param history their content
   * @return the report
   * @throws IllegalArgumentException when there is no finished futures trade in them
   */
  static OwnTradesReport analyse(List<HistoryFileKind> files, AccountHistory history) {
    TradeRebuilder.Result rebuilt = TradeRebuilder.rebuild(history);
    List<OwnTrade> trades = rebuilt.trades();
    if (trades.isEmpty()) {
      throw new IllegalArgumentException(
          "There is no finished futures trade in Fill History. Download a longer period.");
    }
    List<Set<HabitKey>> marks = HabitFinder.mark(trades);
    return new OwnTradesReport(
        List.copyOf(files),
        trades.getFirst().openedAt(),
        trades.stream().map(OwnTrade::closedAt).max(Comparator.naturalOrder()).orElseThrow(),
        totals(trades, history.entries()),
        HabitFinder.judge(trades, marks),
        splits(trades),
        lines(trades, marks),
        rebuilt.stillOpen(),
        rebuilt.skipped(),
        accountDifference(history, rebuilt));
  }

  /** The main numbers. */
  private static Totals totals(List<OwnTrade> trades, List<AccountHistory.Entry> entries) {
    List<OwnTrade> won = trades.stream().filter(OwnTrade::win).toList();
    List<OwnTrade> lost = trades.stream().filter(t -> !t.win()).toList();
    Map<LocalDate, Long> days =
        trades.stream()
            .collect(
                Collectors.groupingBy(t -> IndianTime.day(t.openedAt()), Collectors.counting()));
    return new Totals(
        trades.size(),
        won.size(),
        total(trades, OwnTrade::gross),
        total(trades, OwnTrade::fees),
        total(trades, OwnTrade::funding),
        total(trades, OwnTrade::net),
        average(total(won, OwnTrade::net), won.size()),
        average(total(lost, OwnTrade::net), lost.size()),
        days.size(),
        Math.toIntExact(Collections.max(days.values())),
        middle(won.stream().map(OwnTradesAnalyser::minutes).toList()),
        middle(lost.stream().map(OwnTradesAnalyser::minutes).toList()),
        middle(known(trades, OwnTrade::timesBalance)),
        percent(middle(known(trades, t -> t.shareOfBalance(t.fees())))),
        percent(middle(known(lost, t -> t.shareOfBalance(t.net().negate())))),
        moved(entries, "deposit"),
        moved(entries, "withdrawal"));
  }

  /** Values of the trades for which they are known. */
  private static List<Double> known(List<OwnTrade> trades, Function<OwnTrade, Double> value) {
    return trades.stream().map(value).filter(Objects::nonNull).toList();
  }

  /** A share as a percentage, or {@code null}. */
  private static Double percent(Double share) {
    return share == null ? null : share * 100;
  }

  /** Dollars paid in or taken out, always positive; {@code null} without Asset History. */
  private static BigDecimal moved(List<AccountHistory.Entry> entries, String type) {
    if (entries.isEmpty()) {
      return null;
    }
    return cents(
        sum(entries.stream()
                .filter(e -> type.equals(e.type()) && "USD".equals(e.asset()))
                .map(AccountHistory.Entry::amount)
                .toList())
            .abs());
  }

  /** Every split, each with its groups in a natural order. */
  private static Map<Split, List<GroupLine>> splits(List<OwnTrade> trades) {
    Map<Split, List<GroupLine>> splits = new EnumMap<>(Split.class);
    splits.put(Split.MARKET, group(trades, OwnTrade::contract));
    splits.put(Split.SIDE, group(trades, OwnTradesAnalyser::side));
    splits.put(
        Split.HOUR,
        group(trades, t -> "H%02d".formatted(IndianTime.at(t.openedAt()).getHour() / 4 * 4)));
    splits.put(
        Split.WEEKDAY,
        group(trades, t -> "D" + IndianTime.at(t.openedAt()).getDayOfWeek().getValue()));
    splits.put(Split.HELD, group(trades, t -> band("M", minutes(t), HELD_MINUTES)));
    splits.put(
        Split.SIZE,
        group(
            trades.stream().filter(t -> t.timesBalance() != null).toList(),
            t -> band("X", t.timesBalance(), TIMES_BALANCE)));
    return splits;
  }

  /**
   * The group a value falls in, for example {@code M0005} for under 5 minutes and {@code M9999} for
   * more than the largest limit. Padded, so the names sort by size.
   */
  private static String band(String prefix, double value, int[] limits) {
    for (int limit : limits) {
      if (value < limit) {
        return prefix + "%04d".formatted(limit);
      }
    }
    return prefix + "9999";
  }

  /** Adds up the trades per group. */
  private static List<GroupLine> group(List<OwnTrade> trades, Function<OwnTrade, String> key) {
    Map<String, List<OwnTrade>> groups =
        trades.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    List<GroupLine> lines = new ArrayList<>();
    groups.forEach((name, members) -> {
      BigDecimal net = total(members, OwnTrade::net);
      int wins = (int) members.stream().filter(OwnTrade::win).count();
      lines.add(new GroupLine(name, members.size(), wins, net, average(net, members.size())));
    });
    return lines;
  }

  /** The trades as the page lists them, newest first. */
  private static List<TradeLine> lines(List<OwnTrade> trades, List<Set<HabitKey>> marks) {
    List<TradeLine> lines = new ArrayList<>();
    for (int i = trades.size() - 1; i >= 0; i--) {
      OwnTrade t = trades.get(i);
      lines.add(
          new TradeLine(
              t.contract(),
              side(t),
              t.openedAt(),
              t.closedAt(),
              price(t.entryPrice()),
              price(t.exitPrice()),
              cents(t.largestValue()),
              t.timesBalance(),
              cents(t.fees()),
              // Finer than cents, so the running result ends at the same total.
              t.net().setScale(4, RoundingMode.HALF_UP),
              List.copyOf(marks.get(i))));
    }
    return lines;
  }

  /**
   * Compares the rebuilt results with the money Delta booked. They differ when a file starts in the
   * middle of a trade; the whole report would then be wrong, so the page warns.
   *
   * @return the difference in dollars, or {@code null} when Asset History is missing, does not
   *     cover the trades, or a trade is still open
   */
  private static BigDecimal accountDifference(
      AccountHistory history, TradeRebuilder.Result rebuilt) {
    List<AccountHistory.Entry> entries = history.entries();
    if (entries.isEmpty() || !rebuilt.stillOpen().isEmpty()) {
      return null;
    }
    Instant first = rebuilt.trades().getFirst().openedAt();
    Instant last = history.fills().getLast().at();
    if (entries.getFirst().at().isAfter(first) || entries.getLast().at().isBefore(last)) {
      return null;
    }
    BigDecimal booked =
        sum(
            entries.stream()
                .filter(e -> "cashflow".equals(e.type()) && !e.at().isBefore(first))
                .map(AccountHistory.Entry::amount)
                .toList());
    BigDecimal gross = sum(rebuilt.trades().stream().map(OwnTrade::gross).toList());
    return cents(gross.subtract(booked));
  }

  /** Adds one amount up over trades, in cents. */
  private static BigDecimal total(List<OwnTrade> trades, Function<OwnTrade, BigDecimal> amount) {
    return cents(sum(trades.stream().map(amount).toList()));
  }

  /** The middle value, or {@code null} for none. One very long trade does not move it. */
  private static Double middle(List<Double> values) {
    if (values.isEmpty()) {
      return null;
    }
    List<Double> sorted = values.stream().sorted().toList();
    int half = sorted.size() / 2;
    return sorted.size() % 2 == 1
        ? sorted.get(half)
        : (sorted.get(half - 1) + sorted.get(half)) / 2;
  }

  /** Minutes the trade was open. */
  private static double minutes(OwnTrade trade) {
    return trade.held().toMillis() / 60_000.0;
  }

  /** {@code LONG} or {@code SHORT}, as in the rest of the app. */
  private static String side(OwnTrade trade) {
    return trade.buy() ? "LONG" : "SHORT";
  }

  /** An average price without a long tail of digits. */
  private static BigDecimal price(BigDecimal value) {
    return value.setScale(Math.min(value.scale(), 4), RoundingMode.HALF_UP);
  }
}
