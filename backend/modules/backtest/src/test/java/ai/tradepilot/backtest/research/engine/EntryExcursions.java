package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import java.util.Locale;

/** ADR 0094. Bounds in price points from the entry fill, excluding post-exit bars. */
record EntryExcursions(
    double favMin, double favMax, double advMin, double advMax, boolean dualHit) {
  static EntryExcursions measure(Bars bars, SimulatedTrade t, ExitPlan plan, CostModel costs) {
    int first = bars.indexAtOrAfter(t.entryTime()), last = bars.indexAtOrAfter(t.exitTime()) - 1;
    if (first > last
        || last >= bars.size()
        || bars.openTime(first) != t.entryTime()
        || bars.closeTime(last) != t.exitTime()
        || plan.breakEvenAtR() != 0
        || t.reason() == SimulatedTrade.Exit.END_OF_DATA
        || t.reason() == SimulatedTrade.Exit.BREAK_EVEN)
      throw new IllegalArgumentException("Expected aligned resolved fixed exits");
    int dir = t.direction();
    double entry = t.entryPrice();
    double fav = 0, adv = 0;
    for (int i = first; i < last; i++) {
      fav = Math.max(fav, dir > 0 ? bars.high(i) - entry : entry - bars.low(i));
      adv = Math.max(adv, dir > 0 ? entry - bars.low(i) : bars.high(i) - entry);
    }
    double open = dir * (bars.open(last) - entry);
    fav = Math.max(fav, open);
    adv = Math.max(adv, -open);
    double best = dir > 0 ? bars.high(last) - entry : entry - bars.low(last);
    double worst = dir > 0 ? entry - bars.low(last) : bars.high(last) - entry;
    double favMax = Math.max(fav, best), advMax = Math.max(adv, worst);
    double through = plan.targetPoints() + costs.targetThroughPoints();
    double level = entry + dir * plan.targetPoints() + dir * costs.targetThroughPoints();
    boolean crossed = dir > 0 ? bars.high(last) >= level : bars.low(last) <= level;
    boolean stop = t.reason() == SimulatedTrade.Exit.STOP;
    if (stop) adv = Math.max(adv, plan.stopPoints());
    else if (t.reason() == SimulatedTrade.Exit.TARGET) fav = Math.max(fav, through);
    else {
      fav = favMax;
      adv = advMax;
    }
    if (fav > favMax + 1e-8 || adv > advMax + 1e-8)
      throw new IllegalArgumentException("Exit outside bar");
    return new EntryExcursions(
        fav, Math.max(fav, favMax), adv, Math.max(adv, advMax), stop && crossed);
  }

  static String mean(double sum, int count) {
    return count == 0 ? "" : String.format(Locale.ROOT, "%.7f", sum / count);
  }

  static String required(double targetNet, int targets, double rest, int others) {
    if (targets == 0 || others == 0 || targetNet <= 0 || rest >= 0) return "";
    double loss = -rest / others;
    return mean(loss / (targetNet / targets + loss), 1);
  }

  static void report(String key, PairedReplay.Arm arm, Bars bars, ExitPlan plan, CostModel costs) {
    for (int side : new int[] {0, 1, -1}) {
      int n = 0, targets = 0, positive = 0, half = 0, dual = 0;
      double favLower = 0, favUpper = 0, advLower = 0, advUpper = 0, targetNet = 0, rest = 0;
      for (var o : arm.resolved()) {
        var t = o.trade();
        if (side != 0 && side != t.direction()) continue;
        var x = measure(bars, t, plan, costs);
        n++;
        favLower += x.favMin;
        favUpper += x.favMax;
        advLower += x.advMin;
        advUpper += x.advMax;
        if (x.dualHit) dual++;
        if (t.reason() == SimulatedTrade.Exit.TARGET) {
          targets++;
          targetNet += t.r();
          if (t.r() > 0) positive++;
        } else {
          rest += t.r();
          if (x.favMin >= plan.targetPoints() / 2) half++;
        }
      }
      int others = n - targets;
      System.out.printf(
          Locale.ROOT,
          "PATH,%s,%s,%d,%d,%d,%d,%d,%s,%s,%s,%s,%s,%s,%s,%s%n",
          key,
          side == 0 ? "all" : side > 0 ? "long" : "short",
          n,
          targets,
          positive,
          dual,
          half,
          mean(favLower, n),
          mean(favUpper, n),
          mean(advLower, n),
          mean(advUpper, n),
          mean(targets, n),
          mean(targetNet, targets),
          mean(rest, others),
          required(targetNet, targets, rest, others));
    }
  }
}
