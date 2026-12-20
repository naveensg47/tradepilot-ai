package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.common.strategy.SetupFamily;
import java.util.Map;

/** ADR 0099. A watch may anticipate a setup but cannot initiate a trade. */
final class SweepWatch {
  private SweepWatch() {}

  static int watch(double lo, double hi, double previous) {
    if (!(hi > lo) || previous < lo || previous > hi) return 0;
    double tenth = (hi - lo) / 10;
    return previous <= lo + tenth ? 1 : previous >= hi - tenth ? -1 : 0;
  }

  static void report(
      String symbol,
      PairedReplay.Tape tape,
      PairedReplay.Window w,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules,
      double stress) {
    var bars = tape.bars();
    var study = new EntryDelayStudy(bars, tape.atr(), exit, costs, rules);
    var raw =
        SetupRules.signals(SetupFamily.SWEEP_RECLAIM, Map.of("lookback", 20), tape.indicators());
    var low = tape.indicators().lowestBefore(20);
    var high = tape.indicators().highestBefore(20);
    int first = bars.indexAtOrAfter(w.start().getEpochSecond()) - 1;
    int alerts = 0, hits = 0, total = 0;
    var matched = new CandidateQuality.Bucket();
    var other = new CandidateQuality.Bucket();
    for (int i = first; i < raw.length - 1; i++) {
      // At i-1 close the history for highestBefore(i) is already complete.
      int side = watch(low[i], high[i], bars.close(i - 1));
      if (side != 0) alerts++;
      if (raw[i] == 0) continue;
      total++;
      boolean hit = side == raw[i];
      if (hit) hits++;
      (hit ? matched : other).add(study.replay(bars.openTime(i + 1), raw[i]));
    }
    String prefix =
        "WATCH," + symbol + "," + w.start() + "," + stress + "," + alerts + "," + hits + "," + total
            + ",";
    System.out.println(prefix + "WATCHED," + matched.csv());
    System.out.println(prefix + "OTHER," + other.csv());
  }
}
