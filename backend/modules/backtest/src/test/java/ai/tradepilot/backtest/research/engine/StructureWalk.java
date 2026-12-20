package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** ADR 0104. No live registration or model selection side effects. */
final class StructureWalk {
  private StructureWalk() {}

  record Score(int trades, double net, double dd) {
    static Score of(List<SimulatedTrade> trades) {
      double net = 0, peak = 0, dd = 0;
      for (var t : trades) {
        if (t.reason() == SimulatedTrade.Exit.END_OF_DATA)
          throw new IllegalStateException("Unpurged outcome");
        net += t.r();
        peak = Math.max(peak, net);
        dd = Math.max(dd, peak - net);
      }
      return new Score(trades.size(), net, dd);
    }
  }

  record Arm(int signals, int eligible, Score normal, Score stress) {}

  static final Arm FLAT = new Arm(0, 0, new Score(0, 0, 0), new Score(0, 0, 0));

  static String choose(Map<String, Arm> first, Map<String, Arm> second, boolean requirePositive) {
    String pick = "FLAT";
    double best = Double.NEGATIVE_INFINITY;
    for (var name : new TreeMap<>(first).keySet()) {
      if (name.equals("BENCHMARK")) continue;
      var a = first.get(name).stress();
      var b = second.get(name).stress();
      if (a.trades() + b.trades() < 30 || requirePositive && (a.net() <= 0 || b.net() <= 0))
        continue;
      if (a.net() + b.net() > best) {
        best = a.net() + b.net();
        pick = name;
      }
    }
    return pick;
  }

  static Arm simulate(
      PairedReplay.Tape tape,
      int from,
      byte[] raw,
      boolean screen,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules,
      double tick) {
    var bars = tape.bars();
    byte[] signals = new byte[raw.length];
    int all = 0, kept = 0;
    // A signal at i enters at i+1. The twelfth bar must belong to this month.
    for (int i = from; i + exit.timeStopBars() < raw.length; i++) {
      int d = raw[i];
      if (d == 0) continue;
      all++;
      if (screen) {
        double friction = 2 * (costs.marketFillCost() + costs.fee(bars.close(i), false));
        var interval =
            StructuralSignals.interval(
                d, bars.close(i), d == 1 ? bars.low(i) : bars.high(i), exit, friction, tick);
        if (!interval.contains(bars.open(i + 1) + d * costs.marketFillCost())) continue;
      }
      signals[i] = raw[i];
      kept++;
    }
    var exits = new ExitPlan[] {exit};
    return new Arm(
        all,
        kept,
        Score.of(FastSimulator.run(bars, signals, exits, costs, rules, from, tape.atr())),
        Score.of(
            FastSimulator.run(bars, signals, exits, costs.stressed(1.5), rules, from, tape.atr())));
  }

  static Instant day(int month, int day) {
    return LocalDate.of(2026, month, day).atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  static void report(
      String symbol,
      List<Candle> history,
      RegimeLabeller labeller,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules,
      double tick) {
    Map<String, Arm> first = Map.of(), second = Map.of();
    for (int m = 5; m <= 12; m++) {
      // Lock both choices before preparing this month's tape.
      String selected = choose(first, second, true), challenger = choose(first, second, false);
      Instant start = m == 5 ? day(5, 1).plusSeconds(49 * 300) : day(m, 1);
      var window =
          new PairedReplay.Window(day(5, 1), start, m == 12 ? day(12, 16) : day(m + 1, 1), 3, 3);
      var tape = PairedReplay.prepare(symbol, history, window, labeller);
      int from = tape.bars().indexAtOrAfter(start.getEpochSecond()) - 1;
      Map<String, Arm> arms = new TreeMap<>();
      for (var f : StructuralSignals.Family.values()) {
        var raw = StructuralSignals.generate(tape.bars(), tape.indicators(), f);
        for (boolean screen : new boolean[] {false, true})
          arms.put(
              f.name() + (screen ? "_WINDOW" : ""),
              simulate(tape, from, raw, screen, exit, costs, rules, tick));
      }
      var sweep =
          SetupRules.signals(SetupFamily.SWEEP_RECLAIM, Map.of("lookback", 20), tape.indicators());
      arms.put("BENCHMARK", simulate(tape, from, sweep, false, exit, costs, rules, tick));
      for (var e : arms.entrySet()) print(symbol, m, "ARM", e.getKey(), e.getValue());
      if (m >= 7) {
        print(symbol, m, "SELECTED", selected, arms.getOrDefault(selected, FLAT));
        print(symbol, m, "CHALLENGER", challenger, arms.getOrDefault(challenger, FLAT));
      }
      first = second;
      second = arms;
    }
  }

  static void print(String symbol, int month, String role, String name, Arm a) {
    System.out.printf(
        Locale.ROOT,
        "STRUCTURE,%s,2026-%02d,%s,%s,%d,%d,%d,%.8f,%.8f,%d,%.8f,%.8f%n",
        symbol,
        month,
        role,
        name,
        a.signals(),
        a.eligible(),
        a.normal().trades(),
        a.normal().net(),
        a.normal().dd(),
        a.stress().trades(),
        a.stress().net(),
        a.stress().dd());
  }
}
