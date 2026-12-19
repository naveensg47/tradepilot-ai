package ai.tradepilot.backtest.research.engine;

import java.util.Locale;

/** Two single-variable controls on original isolated entries. */
final class MatchedControls {
  private MatchedControls() {}

  enum Control {
    SPLIT,
    REVERSE
  }

  static EntryDelayStudy earlyLeg(EntryDelayStudy original) {
    var exit = original.exit();
    if (exit.breakEvenAtR() != 0) throw new IllegalArgumentException("Expected a fixed stop");
    var early = new ExitPlan(exit.stopPoints(), exit.targetPoints() / 2, 0, exit.timeStopBars());
    return new EntryDelayStudy(
        original.bars(), original.atr(), early, original.costs(), original.rules());
  }

  static double split(SimulatedTrade original, SimulatedTrade leg) {
    if (original.entryTime() != leg.entryTime()
        || original.direction() != leg.direction()
        || original.entryPrice() != leg.entryPrice()
        || leg.exitTime() > original.exitTime()
        || leg.reason() == SimulatedTrade.Exit.END_OF_DATA)
      throw new IllegalArgumentException("Mismatched partial fill");
    return (original.r() + leg.r()) / 2;
  }

  static void report(String key, PairedReplay.Arm arm, EntryDelayStudy study) {
    var early = earlyLeg(study);
    for (var control : Control.values()) {
      int matched = 0, better = 0, worse = 0, wins = 0, baseWins = 0, targets = 0, earlyFills = 0;
      double before = 0, after = 0, targetDelta = 0, otherDelta = 0;
      for (var o : arm.resolved()) {
        var t = o.trade();
        boolean partial = control == Control.SPLIT;
        var replay =
            partial
                ? early.replay(t.entryTime(), t.direction())
                : study.replay(t.entryTime(), -t.direction());
        var leg = replay.orElseThrow();
        if (leg.reason() == SimulatedTrade.Exit.END_OF_DATA) continue;
        double changed = partial ? split(t, leg) : leg.r();
        if (partial && leg.reason() == SimulatedTrade.Exit.TARGET) earlyFills++;
        matched++;
        before += t.r();
        after += changed;
        if (t.r() > 0) baseWins++;
        if (changed > 0) wins++;
        double delta = changed - t.r();
        if (delta > 1e-8) better++;
        else if (delta < -1e-8) worse++;
        if (t.reason() == SimulatedTrade.Exit.TARGET) {
          targets++;
          targetDelta += delta;
        } else otherDelta += delta;
      }
      System.out.printf(
          Locale.ROOT,
          "CONTROL,%s,%s,%d,%d,%d,%d,%d,%d,%d,%s,%s,%s,%s,%s%n",
          key,
          control,
          matched,
          arm.resolved().size() - matched,
          baseWins,
          wins,
          better,
          worse,
          targets,
          control == Control.SPLIT ? Integer.toString(earlyFills) : "",
          mean(before, matched),
          mean(after, matched),
          mean(targetDelta, targets),
          mean(otherDelta, matched - targets));
    }
  }

  private static String mean(double total, int n) {
    return n > 0 ? String.format(Locale.ROOT, "%.8f", total / n) : "";
  }
}
