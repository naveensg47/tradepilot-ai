package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.common.strategy.SetupFamily;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** ADR 0095. Outcome measurements never feed the candidate. */
final class RegimeDirection {
  private RegimeDirection() {}

  static byte[] reclaim(Bars bars, byte[] sweep, byte[] labels, int stable) {
    if (stable < 1 || sweep.length != bars.size() || labels.length != bars.size())
      throw new IllegalArgumentException("Invalid signal history");
    byte[] out = PairedReplay.select(new byte[sweep.length], sweep, labels, stable);
    var aligned = PairedReplay.select(sweep, new byte[sweep.length], labels, stable);
    for (int i = 1; i < sweep.length; i++) {
      byte side = aligned[i - 1];
      if (side == 0 || labels[i] != labels[i - 1]) continue;
      if (side > 0 ? bars.close(i) > bars.high(i - 1) : bars.close(i) < bars.low(i - 1))
        out[i] = side;
    }
    return out;
  }

  record Endpoint(double points, double net) {}

  static Endpoint endpoint(Bars b, int first, int dir, int horizon, CostModel c) {
    if (first < 0 || horizon < 1 || Math.abs(dir) != 1)
      throw new IllegalArgumentException("Invalid horizon or side");
    if (first > b.size() - horizon) return null;
    int last = first + horizon - 1;
    double entry = b.open(first) + dir * c.marketFillCost();
    double exit = b.close(last) - dir * c.marketFillCost();
    double net =
        dir * (exit - entry)
            - c.fee(entry, false)
            - c.fee(exit, false)
            - c.funding().paid(dir, b.openTime(first), b.closeTime(last), entry);
    return new Endpoint(dir * (b.close(last) - b.open(first)), net);
  }

  private static final class Counts {
    int favourable, adverse, flat, missing, positive;
    double points;

    void add(Endpoint x) {
      if (x == null) {
        missing++;
        return;
      }
      if (x.points() > 0) favourable++;
      else if (x.points() < 0) adverse++;
      else flat++;
      if (x.net() > 0) positive++;
      points += x.points();
    }

    void print(String key) {
      int n = favourable + adverse + flat;
      System.out.printf(
          Locale.ROOT,
          "DIRECTION,%s,%d,%d,%d,%d,%d,%d,%s%n",
          key,
          n,
          favourable,
          adverse,
          flat,
          missing,
          positive,
          n == 0 ? "" : Double.toString(points / n));
    }
  }

  private static void measure(String prefix, PairedReplay.Arm arm, Bars bars, CostModel costs) {
    var counts = new TreeMap<String, Counts>();
    for (var o : arm.resolved()) {
      var t = o.trade();
      int first = bars.indexAtOrAfter(t.entryTime());
      if (first >= bars.size() || bars.openTime(first) != t.entryTime())
        throw new IllegalArgumentException("Entry alignment");
      for (int h : new int[] {3, 12}) {
        String key =
            prefix
                + ","
                + arm.version()
                + ","
                + o.regime()
                + ","
                + (t.direction() > 0 ? "long" : "short")
                + ","
                + h * 5;
        counts
            .computeIfAbsent(key, k -> new Counts())
            .add(endpoint(bars, first, t.direction(), h, costs));
      }
    }
    counts.forEach((key, count) -> count.print(key));
  }

  private static long trends(PairedReplay.Arm arm) {
    return arm.resolved().stream().filter(o -> !o.regime().equals("RANGING")).count();
  }

  static void study(
      String symbol,
      PairedReplay.Tape tape,
      PairedReplay.Window w,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules,
      PairedReplay.Result base,
      double stress) {
    String prefix = symbol + "," + w.start();
    if (stress == 1) {
      measure(prefix, base.reference(), tape.bars(), costs);
      measure(prefix, base.challenger(), tape.bars(), costs);
    }
    var sweep =
        SetupRules.signals(SetupFamily.SWEEP_RECLAIM, Map.of("lookback", 20), tape.indicators());
    var signals = reclaim(tape.bars(), sweep, tape.labels(), w.stableBars());
    var changed =
        PairedReplay.run(
            "trend-reclaim-v1",
            "TREND_RECLAIM",
            "SWEEP_RECLAIM",
            signals,
            tape.labels(),
            tape.bars(),
            tape.atr(),
            w,
            exit,
            costs,
            rules);
    // Exploratory control added after observing sparse trend participation.
    var rangeOnly =
        PairedReplay.run(
            "range-only",
            "NONE",
            "SWEEP_RECLAIM",
            PairedReplay.select(new byte[sweep.length], sweep, tape.labels(), w.stableBars()),
            tape.labels(),
            tape.bars(),
            tape.atr(),
            w,
            exit,
            costs,
            rules);
    System.out.printf(
        Locale.ROOT,
        "RANGE,%s,%.1f,%d,%d,%.6f,%.6f,%.6f%n",
        prefix,
        stress,
        rangeOnly.stats().trades(),
        rangeOnly.censored(),
        rangeOnly.stats().totalR(),
        rangeOnly.stats().maxDrawdownR(),
        changed.stats().totalR() - rangeOnly.stats().totalR());
    var original = base.challenger();
    var a = original.stats();
    var b = changed.stats();
    boolean passes =
        b.trades() >= 30
            && b.avgR() > 0
            && b.totalR() > a.totalR()
            && b.maxDrawdownR() <= a.maxDrawdownR();
    System.out.printf(
        Locale.ROOT,
        "RECLAIM,%s,%.1f,%d,%d,%d,%d,%d,%d,%s,%s,%.6f,%.6f,%.6f,%.6f,%b%n",
        prefix,
        stress,
        a.trades(),
        b.trades(),
        trends(original),
        trends(changed),
        original.censored(),
        changed.censored(),
        a.trades() == 0 ? "" : Double.toString(a.avgR()),
        b.trades() == 0 ? "" : Double.toString(b.avgR()),
        a.totalR(),
        b.totalR(),
        a.maxDrawdownR(),
        b.maxDrawdownR(),
        passes);
  }
}
