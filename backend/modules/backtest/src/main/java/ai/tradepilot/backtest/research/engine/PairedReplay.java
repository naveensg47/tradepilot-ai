package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Offline, isolated strategy arms sharing a checked history prefix, costs and risk settings. */
public final class PairedReplay {
  private PairedReplay() {}

  public record Window(Instant warmup, Instant start, Instant end, int stableBars, double riskPct) {
    public Window {
      if (!warmup.isBefore(start)
          || !start.isBefore(end)
          || stableBars < 1
          || !(riskPct > 0 && riskPct <= 100)
          || !Timeframe.M5.floor(warmup).equals(warmup)
          || !Timeframe.M5.floor(start).equals(start)
          || !Timeframe.M5.floor(end).equals(end))
        throw new IllegalArgumentException(
            "Expected aligned, ordered five minute windows and positive limits");
    }
  }

  public record Observation(SimulatedTrade trade, String regime, String family) {}

  public record Arm(
      String version, int signals, int censored, SliceStats stats, List<Observation> resolved) {}

  public record Result(Arm reference, Arm challenger) {}

  /** Cut before constructing any indicators. No training position is carried into the test. */
  public static Result compare(
      String symbol,
      List<Candle> history,
      Window window,
      RegimeLabeller labeller,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    var candles =
        history.stream()
            .filter(
                c -> !c.openTime().isBefore(window.warmup()) && c.openTime().isBefore(window.end()))
            .toList();
    Instant expected = window.warmup();
    for (var c : candles) {
      if (!c.symbol().equals(symbol)
          || c.timeframe() != Timeframe.M5
          || !c.openTime().equals(expected))
        throw new IllegalArgumentException(
            "Mixed, duplicate, missing or unordered candles near " + expected);
      expected = c.closeTime();
    }
    if (!expected.equals(window.end()))
      throw new IllegalArgumentException("Incomplete study window");
    Bars bars = Bars.of(symbol, Timeframe.M5, candles);
    IndicatorCache indicators = new IndicatorCache(bars);
    byte[] labels = labeller.label(Timeframe.M5, candles);
    byte[] pull =
        SetupRules.signals(SetupFamily.TREND_PULLBACK, Map.of("fast", 9, "slow", 21), indicators);
    byte[] sweep =
        SetupRules.signals(SetupFamily.SWEEP_RECLAIM, Map.of("lookback", 20), indicators);
    byte[] reference = RegimeLabels.calmOnly(pull, labels);
    byte[] adaptive = select(pull, sweep, labels, window.stableBars());
    double[] atr = indicators.atr().clone();
    for (int i = atr.length - 1; i > 0; i--) atr[i] = atr[i - 1];
    for (int i = 0; i < labels.length; i++) if (labels[i] == RegimeLabels.UNKNOWN) reference[i] = 0;
    return new Result(
        run(false, reference, labels, bars, atr, window, exit, costs, rules),
        run(true, adaptive, labels, bars, atr, window, exit, costs, rules));
  }

  static byte[] select(byte[] pull, byte[] sweep, byte[] labels, int minimum) {
    byte[] selected = new byte[labels.length];
    int stable = 0;
    for (int i = 0; i < labels.length; i++) {
      stable = i > 0 && labels[i] == labels[i - 1] ? stable + 1 : 1;
      var slot = RegimeLabels.slot(labels[i]);
      if (slot == null || stable < minimum) continue;
      if (slot == PlaybookRegime.RANGING) selected[i] = sweep[i];
      else if (pull[i] == RegimeLabels.trendDirection(labels[i])) selected[i] = pull[i];
    }
    return selected;
  }

  private static Arm run(
      boolean adaptive,
      byte[] signals,
      byte[] labels,
      Bars bars,
      double[] atr,
      Window w,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    int first = bars.indexAtOrAfter(w.start().getEpochSecond()) - 1;
    int eligible = 0;
    for (int i = first; i < signals.length - 1; i++) if (signals[i] != 0) eligible++;
    var trades = FastSimulator.run(bars, signals, new ExitPlan[] {exit}, costs, rules, first, atr);
    List<Observation> resolved = new ArrayList<>();
    for (var trade : trades) {
      if (trade.reason() == SimulatedTrade.Exit.END_OF_DATA) continue;
      int i = bars.indexAtOrAfter(trade.entryTime()) - 1;
      String family =
          adaptive && RegimeLabels.slot(labels[i]) == PlaybookRegime.RANGING
              ? "SWEEP_RECLAIM"
              : "TREND_PULLBACK";
      resolved.add(new Observation(trade, RegimeLabels.regime(labels[i]).name(), family));
    }
    var stats =
        SliceStats.of(
            resolved.stream().map(Observation::trade).toList(),
            w.start().getEpochSecond(),
            w.end().getEpochSecond(),
            w.riskPct(),
            w.end().getEpochSecond());
    return new Arm(
        adaptive ? "stable-playbook-v1" : "pullback-v1",
        eligible,
        trades.size() - resolved.size(),
        stats,
        List.copyOf(resolved));
  }
}
