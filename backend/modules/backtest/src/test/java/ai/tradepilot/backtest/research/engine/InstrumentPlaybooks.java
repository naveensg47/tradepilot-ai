package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** ADR 0096. Research-only eligibility at the signal close. */
final class InstrumentPlaybooks {
  private InstrumentPlaybooks() {}

  static boolean pays(double entry, int side, double target, CostModel costs) {
    double limit = entry + side * target;
    return entry > 0 && limit > 0 && target > costs.fee(entry, false) + costs.fee(limit, true);
  }

  static boolean rangeRoom(
      Bars bars, int i, int side, double high, double low, double entry, double required) {
    if (!(high > low) || bars.high(i) > high && bars.low(i) < low) return false;
    return (side > 0 ? high - entry : entry - low) >= required;
  }

  static boolean momentum(Bars b, int i, int side, double priorAtr, double target) {
    if (i < 11 || !(priorAtr > 0)) return false;
    double span = b.high(i) - b.low(i);
    if (!(span > 0 && span <= 2 * priorAtr) || side * (b.close(i) - b.open(i)) <= 0) return false;
    double wick = side > 0 ? b.high(i) - b.close(i) : b.close(i) - b.low(i);
    if (wick > span / 4) return false;
    double high = b.high(i), low = b.low(i);
    for (int j = i - 11; j < i; j++) {
      high = Math.max(high, b.high(j));
      low = Math.min(low, b.low(j));
    }
    return high - low >= target;
  }

  static byte[] qualify(
      PairedReplay.Tape tape, byte[] signals, boolean gold, ExitPlan exit, CostModel costs) {
    var b = tape.bars();
    var highs = tape.indicators().highestBefore(20);
    var lows = tape.indicators().lowestBefore(20);
    byte[] out = new byte[b.size()];
    for (int i = 1; i < b.size(); i++) {
      byte side = signals[i];
      if (side == 0) continue;
      double entry = b.close(i) + side * costs.marketFillCost();
      if (!pays(entry, side, exit.targetPoints(), costs)) continue;
      boolean ok =
          gold
              ? rangeRoom(
                  b,
                  i,
                  side,
                  highs[i],
                  lows[i],
                  entry,
                  exit.targetPoints() + costs.targetThroughPoints())
              : momentum(b, i, side, tape.atr()[i], exit.targetPoints());
      if (ok) out[i] = side;
    }
    return out;
  }

  static void report(
      String symbol,
      List<Candle> history,
      RegimeLabeller labeller,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    boolean gold = symbol.equals("XAUTUSD");
    var family = gold ? SetupFamily.SWEEP_RECLAIM : SetupFamily.BREAKOUT;
    var params = gold ? Map.of("lookback", 20) : Map.of("lookback", 20, "trend", 50);
    var sep = Instant.parse("2026-09-01T00:00:00Z");
    var oct = Instant.parse("2026-10-01T00:00:00Z");
    var nov = Instant.parse("2026-11-01T00:00:00Z");
    var dec = Instant.parse("2026-12-01T00:00:00Z");
    for (var w :
        List.of(
            new PairedReplay.Window(sep, oct, nov, 3, 3),
            new PairedReplay.Window(sep, nov, dec, 3, 3),
            new PairedReplay.Window(nov, dec, Instant.parse("2026-12-16T00:00:00Z"), 3, 3))) {
      var tape = PairedReplay.prepare(symbol, history, w, labeller);
      var raw = SetupRules.signals(family, params, tape.indicators());
      var empty = new byte[raw.length];
      var baseline =
          PairedReplay.select(
              gold ? empty : raw, gold ? raw : empty, tape.labels(), w.stableBars());
      for (double stress : new double[] {1, 1.5}) {
        var model = costs.stressed(stress);
        var candidate = qualify(tape, baseline, gold, exit, model);
        var a = run(family.name(), baseline, tape, w, exit, model, rules);
        var b = run(family.name() + "_SPECIALIZED", candidate, tape, w, exit, model, rules);
        var x = a.stats();
        var y = b.stats();
        boolean enough = y.trades() >= (w.start().equals(dec) ? 15 : 30);
        String result =
            !enough
                ? "SPARSE"
                : y.avgR() > 0 && y.totalR() > x.totalR() && y.maxDrawdownR() <= x.maxDrawdownR()
                    ? "PASS"
                    : "FAIL";
        System.out.printf(
            Locale.ROOT,
            "SPECIAL,%s,%s,%.1f,%s,%d,%d,%d,%d,%d,%d,%d,%d,%s,%s,%.6f,%.6f,%.6f,%.6f,%s%n",
            symbol,
            w.start(),
            stress,
            family,
            a.signals(),
            b.signals(),
            a.censored(),
            b.censored(),
            x.trades(),
            y.trades(),
            x.wins(),
            y.wins(),
            x.trades() == 0 ? "" : Double.toString(x.avgR()),
            y.trades() == 0 ? "" : Double.toString(y.avgR()),
            x.totalR(),
            y.totalR(),
            x.maxDrawdownR(),
            y.maxDrawdownR(),
            result);
      }
    }
  }

  private static PairedReplay.Arm run(
      String name,
      byte[] signals,
      PairedReplay.Tape tape,
      PairedReplay.Window w,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    return PairedReplay.run(
        name, name, name, signals, tape.labels(), tape.bars(), tape.atr(), w, exit, costs, rules);
  }
}
