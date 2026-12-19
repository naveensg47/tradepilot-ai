package ai.tradepilot.backtest.research.engine;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Diagnostic comparison of two independent portfolio paths from identical inputs. */
final class HalfwayStudy {
  private HalfwayStudy() {}

  static ExitPlan protect(ExitPlan fixed) {
    if (fixed.breakEvenAtR() != 0) throw new IllegalArgumentException("Expected fixed baseline");
    return new ExitPlan(
        fixed.stopPoints(), fixed.targetPoints(), fixed.rewardToRisk() / 2, fixed.timeStopBars());
  }

  record Entry(long time, int direction) {
    Entry(SimulatedTrade t) {
      this(t.entryTime(), t.direction());
    }
  }

  record Changes(
      int matched, int lostTargets, int gainedTargets, int entryStops, double entryStopR) {}

  static Changes changes(List<SimulatedTrade> original, List<SimulatedTrade> changed) {
    var byEntry = new HashMap<Entry, SimulatedTrade>();
    for (var t : original)
      if (byEntry.put(new Entry(t), t) != null)
        throw new IllegalArgumentException("Duplicate original entry");
    int matched = 0, lost = 0, gained = 0, stops = 0;
    double stopR = 0;
    for (var t : changed) {
      if (t.reason() == SimulatedTrade.Exit.BREAK_EVEN) {
        stops++;
        stopR += t.r();
      }
      var old = byEntry.get(new Entry(t));
      if (old == null) continue;
      matched++;
      boolean before = old.reason() == SimulatedTrade.Exit.TARGET;
      boolean after = t.reason() == SimulatedTrade.Exit.TARGET;
      if (before && !after) lost++;
      if (!before && after) gained++;
    }
    return new Changes(matched, lost, gained, stops, stopR);
  }

  static void report(String prefix, PairedReplay.Arm base, PairedReplay.Arm changed) {
    var a = base.stats();
    var b = changed.stats();
    var c =
        changes(
            base.resolved().stream().map(PairedReplay.Observation::trade).toList(),
            changed.resolved().stream().map(PairedReplay.Observation::trade).toList());
    System.out.printf(
        Locale.ROOT,
        "HALF,%s,%s,%d,%d,%d,%d,%d,%d,%d,%d,%.7f,%.7f,%.7f,%s,%s,%.7f,%.7f%n",
        prefix,
        base.version(),
        a.trades(),
        b.trades(),
        base.censored(),
        changed.censored(),
        c.matched,
        c.lostTargets,
        c.gainedTargets,
        c.entryStops,
        c.entryStopR,
        a.totalR(),
        b.totalR(),
        a.trades() == 0 ? "" : Double.toString(a.avgR()),
        b.trades() == 0 ? "" : Double.toString(b.avgR()),
        a.maxDrawdownR(),
        b.maxDrawdownR());
  }
}
