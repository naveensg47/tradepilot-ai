package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.strategy.SetupFamily;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** ADR 0098. Independent next-open observations, never a portfolio return. */
final class CandidateQuality {
  private CandidateQuality() {}

  static byte[] selected(SetupFamily family, byte[] raw, byte[] labels, int stable) {
    byte[] blank = new byte[raw.length];
    return switch (family) {
      case TREND_PULLBACK -> PairedReplay.select(raw, blank, labels, stable);
      case SWEEP_RECLAIM -> PairedReplay.select(blank, raw, labels, stable);
      default -> throw new IllegalArgumentException("Unsupported family");
    };
  }

  static final class Bucket {
    int unavailable, cut, n, wins;
    double net, cost;

    void add(Optional<SimulatedTrade> result) {
      if (result.isEmpty()) {
        unavailable++;
        return;
      }
      var t = result.get();
      if (t.reason() == SimulatedTrade.Exit.END_OF_DATA) {
        cut++;
        return;
      }
      n++;
      if (t.r() > 0) wins++;
      net += t.r();
      cost += t.costR();
    }

    String csv() {
      return unavailable
          + ","
          + cut
          + ","
          + n
          + ","
          + wins
          + ","
          + (n == 0
              ? ",,"
              : String.format(Locale.ROOT, "%.7f,%.7f,%.7f", (net + cost) / n, cost / n, net / n));
    }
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
    int first = bars.indexAtOrAfter(w.start().getEpochSecond()) - 1;
    var groups = new TreeMap<String, Bucket>();
    for (var family : List.of(SetupFamily.TREND_PULLBACK, SetupFamily.SWEEP_RECLAIM)) {
      var raw =
          SetupRules.signals(
              family,
              family == SetupFamily.TREND_PULLBACK
                  ? Map.of("fast", 9, "slow", 21)
                  : Map.of("lookback", 20),
              tape.indicators());
      var kept = selected(family, raw, tape.labels(), w.stableBars());
      for (int i = first; i < raw.length - 1; i++) {
        if (raw[i] == 0) continue;
        var trade = study.replay(bars.openTime(i + 1), raw[i]);
        var regime = RegimeLabels.regime(tape.labels()[i]);
        String key = family + "," + (kept[i] == 0 ? "REJECT" : "KEEP") + ",";
        for (String label : List.of("ALL", regime == null ? "UNKNOWN" : regime.name()))
          groups.computeIfAbsent(key + label, k -> new Bucket()).add(trade);
      }
    }
    groups.forEach((k, v) ->
        System.out.println(
            "CANDIDATE," + symbol + "," + w.start() + "," + stress + "," + k + "," + v.csv()));
  }
}
