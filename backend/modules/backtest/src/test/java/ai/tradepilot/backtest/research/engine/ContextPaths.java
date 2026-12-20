package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import java.util.Arrays;
import java.util.Locale;
import java.util.OptionalDouble;

/** ADR 0100. Only isolated counterfactuals on resolved entries. */
final class ContextPaths {
  private ContextPaths() {}

  static int boundary(Bars b, int entry, int count) {
    return entry - Math.floorMod(b.openTime(entry) / 300, count);
  }

  static boolean agrees(Bars b, int entry, int count, int side) {
    int end = boundary(b, entry, count);
    return end >= count && side * (b.close(end - 1) - b.open(end - count)) > 0;
  }

  static double capacity(Bars b, int entry) {
    int end = boundary(b, entry, 12);
    if (end < 72) return Double.NaN;
    double[] ranges = new double[6];
    for (int j = 0; j < 6; j++, end -= 12) {
      double hi = b.high(end - 1), lo = b.low(end - 1);
      for (int i = end - 12; i < end; i++) {
        hi = Math.max(hi, b.high(i));
        lo = Math.min(lo, b.low(i));
      }
      ranges[j] = hi - lo;
    }
    Arrays.sort(ranges);
    return (ranges[2] + ranges[3]) / 2;
  }

  static OptionalDouble structural(
      Bars b, int entry, SimulatedTrade t, ExitPlan plan, CostModel costs) {
    int d = t.direction();
    double edge = d > 0 ? b.low(entry - 1) : b.high(entry - 1);
    for (int i = entry; b.closeTime(i) < t.exitTime(); i++) {
      if (d * (b.close(i) - edge) >= 0) continue;
      double open = b.open(i + 1);
      double move = d * (open - t.entryPrice());
      if (move <= -plan.stopPoints() || move >= plan.targetPoints()) return OptionalDouble.empty();
      double fill = open - d * costs.marketFillCost();
      double friction =
          costs.fee(t.entryPrice(), false)
              + costs.fee(fill, false)
              + costs.funding().paid(d, t.entryTime(), b.openTime(i + 1), t.entryPrice());
      return OptionalDouble.of((d * (fill - t.entryPrice()) - friction) / plan.stopPoints());
    }
    return OptionalDouble.empty();
  }

  static void report(
      String symbol,
      PairedReplay.Tape tape,
      PairedReplay.Signals signals,
      PairedReplay.Window w,
      ExitPlan plan,
      CostModel costs,
      TradingRules rules,
      double stress) {
    var arm = PairedReplay.evaluate(tape, signals, w, plan, costs, rules).challenger();
    var b = tape.bars();
    for (String policy : new String[] {"BASE", "CAPACITY", "ALIGN", "BOTH", "STRUCTURE"}) {
      int retained = 0, targets = 0, changed = 0, saved = 0, cut = 0;
      double net = 0;
      for (var o : arm.resolved()) {
        var t = o.trade();
        int i = b.indexAtOrAfter(t.entryTime());
        boolean room =
            capacity(b, i)
                >= plan.targetPoints()
                    + 2 * (costs.marketFillCost() + costs.fee(b.close(i - 1), false));
        boolean aligned = agrees(b, i, 3, t.direction()) && agrees(b, i, 12, t.direction());
        if (((policy.equals("CAPACITY") || policy.equals("BOTH")) && !room)
            || ((policy.equals("ALIGN") || policy.equals("BOTH")) && !aligned)) continue;
        retained++;
        var alt =
            policy.equals("STRUCTURE") ? structural(b, i, t, plan, costs) : OptionalDouble.empty();
        if (alt.isPresent()) {
          changed++;
          if (t.r() < 0 && alt.getAsDouble() > t.r()) saved++;
          if (t.r() > 0 && alt.getAsDouble() < t.r()) cut++;
        } else if (t.reason() == SimulatedTrade.Exit.TARGET) targets++;
        net += alt.orElse(t.r());
      }
      int n = arm.resolved().size();
      System.out.printf(
          Locale.ROOT,
          "CONTEXT,%s,%s,%.1f,%s,%d,%d,%d,%d,%d,%d,%s,%s%n",
          symbol,
          w.start(),
          stress,
          policy,
          n,
          retained,
          targets,
          changed,
          saved,
          cut,
          mean(net, n),
          mean(net, retained));
    }
  }

  static String mean(double value, int n) {
    return n == 0 ? "" : String.format(Locale.ROOT, "%.7f", value / n);
  }
}
