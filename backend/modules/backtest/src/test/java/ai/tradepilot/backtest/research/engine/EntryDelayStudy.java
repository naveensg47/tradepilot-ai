package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import java.util.Locale;
import java.util.Optional;

/** Isolated timing sensitivity on validated ADR 0092 bars. No new portfolio path. */
record EntryDelayStudy(
    Bars bars, double[] atr, ExitPlan exit, CostModel costs, TradingRules rules) {
  Optional<SimulatedTrade> replay(long entry, int direction) {
    int i = bars.indexAtOrAfter(entry);
    if (i >= bars.size()) return Optional.empty();
    if (i < 1 || bars.openTime(i) != entry || Math.abs(direction) != 1)
      throw new IllegalArgumentException("Invalid entry");
    byte[] signals = new byte[bars.size()];
    signals[i - 1] = (byte) direction;
    return FastSimulator.run(bars, signals, new ExitPlan[] {exit}, costs, rules, i - 1, atr)
        .stream()
        .findFirst();
  }

  static void report(
      String key,
      PairedReplay.Arm arm,
      Bars bars,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    var atr = new IndicatorCache(bars).atr().clone();
    for (int i = atr.length - 1; i > 0; i--) atr[i] = atr[i - 1];
    var study = new EntryDelayStudy(bars, atr, exit, costs, rules);
    int unavailable = 0, censored = 0, better = 0, worse = 0, tied = 0;
    double original = 0, delayed = 0;
    for (var o : arm.resolved()) {
      var t = o.trade();
      if (!study.replay(t.entryTime(), t.direction()).orElseThrow().equals(t))
        throw new IllegalStateException("Original trade mismatch");
      var next = study.replay(t.entryTime() + 300, t.direction());
      if (next.isEmpty()) {
        unavailable++;
        continue;
      }
      var later = next.get();
      if (later.reason() == SimulatedTrade.Exit.END_OF_DATA) {
        censored++;
        continue;
      }
      original += t.r();
      delayed += later.r();
      double delta = later.r() - t.r();
      if (delta > 1e-8) better++;
      else if (delta < -1e-8) worse++;
      else tied++;
    }
    ShadowPaths.report(key, arm, study);
    MatchedControls.report(key, arm, study);
    int n = better + worse + tied;
    System.out.printf(
        Locale.ROOT,
        "DELAY,%s,%d,%d,%d,%d,%d,%d,%d,%s%n",
        key,
        arm.resolved().size(),
        unavailable,
        censored,
        n,
        better,
        worse,
        tied,
        n == 0
            ? ",,"
            : String.format(
                Locale.ROOT,
                "%.7f,%.7f,%.7f",
                original / n,
                delayed / n,
                (delayed - original) / n));
  }
}
