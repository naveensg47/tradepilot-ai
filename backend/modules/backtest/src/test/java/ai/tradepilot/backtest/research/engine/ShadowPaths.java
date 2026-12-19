package ai.tradepilot.backtest.research.engine;

import java.util.Locale;
import java.util.Optional;

/** ADR 0097. Offline only, never schedules an order. */
final class ShadowPaths {
  private ShadowPaths() {}

  static boolean retry(
      double open, double high, double low, double close, int side, ExitPlan plan) {
    double adverse = side > 0 ? open - low : high - open;
    double favorable = side > 0 ? high - open : open - low;
    double move = (close - open) * side;
    return adverse > 0
        && adverse < plan.stopPoints()
        && favorable < plan.targetPoints()
        && move > 0
        && move <= plan.stopPoints() / 4;
  }

  private static String result(Optional<SimulatedTrade> trade) {
    return trade
        .map(t -> t.reason() == SimulatedTrade.Exit.END_OF_DATA ? "cut" : Double.toString(t.r()))
        .orElse("miss");
  }

  static EntryDelayStudy horizon(EntryDelayStudy base, int bars) {
    var e = base.exit();
    return new EntryDelayStudy(
        base.bars(),
        base.atr(),
        new ExitPlan(e.stopPoints(), e.targetPoints(), e.breakEvenAtR(), bars),
        base.costs(),
        base.rules());
  }

  static void report(String key, PairedReplay.Arm arm, EntryDelayStudy base) {
    var bars = base.bars();
    var shortExit = horizon(base, 6);
    var longExit = horizon(base, 18);
    for (var o : arm.resolved()) {
      var t = o.trade();
      int d = t.direction();
      long time = t.entryTime();
      int i = bars.indexAtOrAfter(time);
      boolean eligible =
          retry(bars.open(i), bars.high(i), bars.low(i), bars.close(i), d, base.exit());
      System.out.printf(
          Locale.ROOT,
          "SHADOW,%s,%s,%s,%s,%s,%b,%s,%s%n",
          key,
          t.reason(),
          t.r(),
          result(base.replay(time + 300, d)),
          result(base.replay(time + 600, d)),
          eligible,
          result(shortExit.replay(time, d)),
          result(longExit.replay(time, d)));
    }
  }
}
