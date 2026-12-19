package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

/** Offline causal anti-chase filter. Only signal generation differs between arms. */
final class EntryLocationStudy {
  private EntryLocationStudy() {}

  static byte[] filter(Bars bars, byte[] signals) {
    if (signals.length != bars.size()) throw new IllegalArgumentException("One signal per candle");
    byte[] out = new byte[signals.length];
    for (int i = 11; i < signals.length; i++) {
      if (signals[i] == 0) continue;
      double low = bars.low(i), high = bars.high(i);
      for (int j = i - 11; j < i; j++) {
        low = Math.min(low, bars.low(j));
        high = Math.max(high, bars.high(j));
      }
      double mid = low + (high - low) / 2;
      if (high > low && signals[i] * (bars.close(i) - mid) <= 0) out[i] = signals[i];
    }
    return out;
  }

  private static Instant start(YearMonth m) {
    return m.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  static void report(
      String symbol,
      List<Candle> history,
      RegimeLabeller labeller,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    var warm = YearMonth.of(2026, symbol.equals("BTCUSD") ? 1 : 5);
    for (int i = 1; i <= 3; i++) {
      var w =
          new PairedReplay.Window(
              start(warm), start(warm.plusMonths(i)), start(warm.plusMonths(i + 1)), 3, 3);
      var tape = PairedReplay.prepare(symbol, history, w, labeller);
      var s = PairedReplay.signals(tape, w);
      var filtered =
          new PairedReplay.Signals(
              filter(tape.bars(), s.reference()), filter(tape.bars(), s.adaptive()));
      for (double factor : new double[] {1, 1.5}) {
        var original = PairedReplay.evaluate(tape, s, w, exit, costs.stressed(factor), rules);
        var changed = PairedReplay.evaluate(tape, filtered, w, exit, costs.stressed(factor), rules);
        String key = symbol + "," + w.start() + "," + factor;
        compare(key, original.reference(), changed.reference());
        compare(key, original.challenger(), changed.challenger());
      }
    }
  }

  private static void compare(String key, PairedReplay.Arm original, PairedReplay.Arm changed) {
    var a = original.stats();
    var b = changed.stats();
    boolean pass =
        b.trades() >= 30
            && b.avgR() > 0
            && b.totalR() > a.totalR()
            && b.maxDrawdownR() <= a.maxDrawdownR();
    System.out.printf(
        Locale.ROOT,
        "LOCATION,%s,%s,%d,%d,%d,%d,%d,%d,%s,%s,%.6f,%.6f,%.6f,%.6f,%b%n",
        key,
        original.version(),
        original.signals(),
        changed.signals(),
        original.censored(),
        changed.censored(),
        a.trades(),
        b.trades(),
        a.trades() == 0 ? "" : Double.toString(a.avgR()),
        b.trades() == 0 ? "" : Double.toString(b.avgR()),
        a.totalR(),
        b.totalR(),
        a.maxDrawdownR(),
        b.maxDrawdownR(),
        pass);
  }
}
