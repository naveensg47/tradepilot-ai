package ai.tradepilot.journal.performance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Turns closed trades into a {@link PerformanceReport}. A pure function: same trades in, same
 * report out, no clock and no database, so every number can be checked by hand in a test.
 *
 * <p>Definitions (the standard ones traders use):
 *
 * <ul>
 *   <li><b>Win rate</b> = trades with a positive result ÷ all trades. Break-even counts as a loss,
 *       because after fees it did not help.
 *   <li><b>Expectancy</b> = average result per trade = win rate × average win + loss rate × average
 *       loss. Positive means the way of trading makes money over many trades, whatever the win
 *       rate.
 *   <li><b>Profit factor</b> = money won ÷ money lost. Above 1 is profitable; 1.5+ is healthy.
 *   <li><b>Maximum drawdown</b> = the deepest fall of the running result below its previous high,
 *       which is what the trader actually had to sit through.
 * </ul>
 */
public final class PerformanceCalculator {

  private static final int MONEY_SCALE = 4;

  /** Display order of market kinds; anything else (a future label) is appended after these. */
  private static final List<String> MARKET_KIND_ORDER =
      List.of("TRENDING_UP", "TRENDING_DOWN", "RANGING", "CHAOTIC", PerformanceReport.UNKNOWN_KIND);

  private PerformanceCalculator() {}

  /**
   * Computes the report.
   *
   * @param since start of the period, or null for all time
   * @param trades closed trades, oldest first
   * @param discipline the discipline record for the same period
   * @return the report
   */
  public static PerformanceReport compute(
      Instant since, List<ClosedTrade> trades, DisciplineRecord discipline) {
    return compute(since, trades, discipline, "EXCHANGE");
  }

  /**
   * Computes the report for an account in a known mode (R10).
   *
   * @param since start of the period, or null for all time
   * @param trades closed exchange trades, oldest first
   * @param discipline the discipline record for the same period
   * @param mode the account's trading mode now
   * @return the report
   */
  public static PerformanceReport compute(
      Instant since, List<ClosedTrade> trades, DisciplineRecord discipline, String mode) {
    int feesUnknown = 0;
    int wins = 0;
    BigDecimal net = BigDecimal.ZERO;
    BigDecimal fees = BigDecimal.ZERO;
    BigDecimal won = BigDecimal.ZERO;
    BigDecimal lost = BigDecimal.ZERO;
    BigDecimal best = null;
    BigDecimal worst = null;
    double sumR = 0;
    int countR = 0;
    int winStreak = 0;
    int lossStreak = 0;
    int longestWin = 0;
    int longestLoss = 0;
    BigDecimal startEquity = trades.isEmpty() ? null : trades.getFirst().equityAtEntry();
    BigDecimal peak = BigDecimal.ZERO;
    BigDecimal maxDrawdown = BigDecimal.ZERO;
    Double maxDrawdownPct = startEquity == null || startEquity.signum() <= 0 ? null : 0.0;
    List<PerformanceReport.EquityPoint> curve = new ArrayList<>(trades.size());

    for (ClosedTrade t : trades) {
      BigDecimal pnl = t.pnl();
      net = net.add(pnl);
      if (t.fees() == null) {
        feesUnknown++;
      } else {
        fees = fees.add(t.fees());
      }
      best = best == null || pnl.compareTo(best) > 0 ? pnl : best;
      worst = worst == null || pnl.compareTo(worst) < 0 ? pnl : worst;
      if (t.win()) {
        wins++;
        won = won.add(pnl);
        winStreak++;
        lossStreak = 0;
      } else {
        lost = lost.add(pnl.negate());
        lossStreak++;
        winStreak = 0;
      }
      longestWin = Math.max(longestWin, winStreak);
      longestLoss = Math.max(longestLoss, lossStreak);
      Optional<Double> r = t.resultR();
      if (r.isPresent()) {
        sumR += r.get();
        countR++;
      }
      // Drawdown on the running result; as a percentage of the balance at the high point.
      if (net.compareTo(peak) > 0) {
        peak = net;
      }
      BigDecimal fall = peak.subtract(net);
      if (fall.compareTo(maxDrawdown) > 0) {
        maxDrawdown = fall;
      }
      if (maxDrawdownPct != null) {
        double highBalance = startEquity.add(peak).doubleValue();
        double pct = highBalance > 0 ? fall.doubleValue() / highBalance * 100 : 0;
        maxDrawdownPct = Math.max(maxDrawdownPct, pct);
      }
      curve.add(new PerformanceReport.EquityPoint(t.closedAt(), t.id(), net));
    }

    int n = trades.size();
    int losses = n - wins;
    return new PerformanceReport(
        since,
        n,
        wins,
        losses,
        n == 0 ? null : round1(wins * 100.0 / n),
        net,
        fees,
        wins == 0 ? null : divide(won, wins),
        losses == 0 ? null : divide(lost.negate(), losses),
        n == 0 ? BigDecimal.ZERO : divide(net, n),
        countR == 0 ? null : round2(sumR / countR),
        lost.signum() == 0 ? null : round2(won.doubleValue() / lost.doubleValue()),
        best,
        worst,
        maxDrawdown,
        maxDrawdownPct == null ? null : round2(maxDrawdownPct),
        longestWin,
        longestLoss,
        winStreak > 0 ? winStreak : -lossStreak,
        bySymbol(trades),
        curve,
        discipline,
        mode,
        feesUnknown,
        bySide(trades),
        byMarketKind(trades));
  }

  /**
   * Splits the result into buys and sells. Both rows are always there, so a side with no trades
   * shows as zero trades rather than going missing (ADR-0055 amendment 1).
   */
  private static List<PerformanceReport.GroupLine> bySide(List<ClosedTrade> trades) {
    Map<String, List<ClosedTrade>> groups = new LinkedHashMap<>();
    groups.put("LONG", new ArrayList<>());
    groups.put("SHORT", new ArrayList<>());
    trades.forEach(t -> groups.computeIfAbsent(t.direction(), k -> new ArrayList<>()).add(t));
    return lines(groups);
  }

  /**
   * Splits the result by the kind of market the trade was decided in, in a fixed order (trending
   * up, trending down, ranging, choppy, not recorded); only kinds that had trades are listed.
   */
  private static List<PerformanceReport.GroupLine> byMarketKind(List<ClosedTrade> trades) {
    Map<String, List<ClosedTrade>> groups = new LinkedHashMap<>();
    for (String kind : MARKET_KIND_ORDER) {
      groups.put(kind, new ArrayList<>());
    }
    trades.forEach(t -> {
      String kind = t.regime() == null ? PerformanceReport.UNKNOWN_KIND : t.regime();
      groups.computeIfAbsent(kind, k -> new ArrayList<>()).add(t);
    });
    groups.values().removeIf(List::isEmpty);
    return lines(groups);
  }

  /** Builds one line per group, keeping the map's order. */
  private static List<PerformanceReport.GroupLine> lines(Map<String, List<ClosedTrade>> groups) {
    return groups.entrySet().stream()
        .map(e -> {
          List<ClosedTrade> list = e.getValue();
          int count = list.size();
          int wins = (int) list.stream().filter(ClosedTrade::win).count();
          BigDecimal net =
              list.stream().map(ClosedTrade::pnl).reduce(BigDecimal.ZERO, BigDecimal::add);
          return new PerformanceReport.GroupLine(
              e.getKey(),
              count,
              wins,
              count == 0 ? null : round1(wins * 100.0 / count),
              net,
              count == 0 ? null : divide(net, count));
        })
        .toList();
  }

  /** Splits the result per instrument, in order of first appearance. */
  private static List<PerformanceReport.SymbolLine> bySymbol(List<ClosedTrade> trades) {
    Map<String, List<ClosedTrade>> groups = new LinkedHashMap<>();
    trades.forEach(t -> groups.computeIfAbsent(t.symbol(), k -> new ArrayList<>()).add(t));
    return groups.entrySet().stream()
        .map(e -> {
          List<ClosedTrade> list = e.getValue();
          long wins = list.stream().filter(ClosedTrade::win).count();
          BigDecimal net =
              list.stream().map(ClosedTrade::pnl).reduce(BigDecimal.ZERO, BigDecimal::add);
          return new PerformanceReport.SymbolLine(
              e.getKey(),
              list.size(),
              round1(wins * 100.0 / list.size()),
              net,
              divide(net, list.size()));
        })
        .toList();
  }

  /** Money divided by a count, to 4 decimals. */
  private static BigDecimal divide(BigDecimal money, int count) {
    return money.divide(BigDecimal.valueOf(count), MONEY_SCALE, RoundingMode.HALF_EVEN);
  }

  private static double round1(double value) {
    return Math.round(value * 10) / 10.0;
  }

  private static double round2(double value) {
    return Math.round(value * 100) / 100.0;
  }
}
