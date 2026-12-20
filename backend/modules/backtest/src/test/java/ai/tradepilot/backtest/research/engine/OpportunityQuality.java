package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** ADR 0101. Independent simulations only. No portfolio or production filters. */
final class OpportunityQuality {
  private OpportunityQuality() {}

  private static boolean during(Instant time, String zone, int start) {
    int minute = time.atZone(ZoneId.of(zone)).toLocalTime().toSecondOfDay() / 60;
    return minute >= start && minute < start + 120;
  }

  static String session(Instant time) {
    if (during(time, "Europe/London", 480)) return "LONDON";
    if (during(time, "America/New_York", 570)) return "NEW_YORK";
    if (during(time, "Asia/Tokyo", 540)) return "TOKYO";
    return "OTHER";
  }

  static String structure(byte[] labels, int at) {
    boolean changed = false;
    for (int i = at - 3; i <= at; i++) {
      if (labels[i] == RegimeLabels.UNKNOWN) return "UNKNOWN";
      if (i < at && labels[i] != labels[i + 1]) changed = true;
    }
    return changed ? "TRANSITION" : "STABLE";
  }

  static double movement(Bars b, int end, int d) {
    if (end < 288) return Double.NaN;
    double[] moves = new double[24];
    for (int k = 0; k < 24; k++, end -= 12) {
      double start = b.open(end - 12);
      for (int i = end - 12; i < end; i++)
        moves[k] = Math.max(moves[k], d * ((d == 1 ? b.high(i) : b.low(i)) - start));
    }
    Arrays.sort(moves);
    return (moves[11] + moves[12]) / 2;
  }

  static boolean strongSweep(Bars b, int i, int d, double lo, double hi) {
    double width = b.high(i) - b.low(i);
    if (!(width > 0)) return false;
    return d > 0
        ? b.low(i) < lo && b.high(i) <= hi && b.close(i) >= b.high(i) - width / 4
        : b.high(i) > hi && b.low(i) >= lo && b.close(i) <= b.low(i) + width / 4;
  }

  static boolean momentum(Bars b, int i, int d, double atr) {
    return atr > 0 && d * (b.close(i) - b.close(i - 3)) >= atr;
  }

  static void report(
      String symbol,
      List<Candle> history,
      RegimeLabeller labeller,
      ExitPlan exit,
      CostModel costs,
      TradingRules rules) {
    String[] dates = {"2026-10-01", "2026-11-01", "2026-12-01", "2026-12-16"};
    for (int j = 0; j < 3; j++) {
      var w =
          new PairedReplay.Window(
              Instant.parse("2026-09-01T00:00:00Z"),
              Instant.parse(dates[j] + "T00:00:00Z"),
              Instant.parse(dates[j + 1] + "T00:00:00Z"),
              3,
              3);
      var tape = PairedReplay.prepare(symbol, history, w, labeller);
      for (var family :
          List.of(SetupFamily.SWEEP_RECLAIM, SetupFamily.TREND_PULLBACK, SetupFamily.BREAKOUT)) {
        var params =
            switch (family) {
              case TREND_PULLBACK -> Map.of("fast", 9, "slow", 21);
              case BREAKOUT -> Map.of("lookback", 20, "trend", 50);
              default -> Map.of("lookback", 20);
            };
        var signals = SetupRules.signals(family, params, tape.indicators());
        for (double stress : new double[] {1, 1.5}) {
          String key = symbol + "," + dates[j] + "," + stress + "," + family;
          study(
              key,
              tape,
              w,
              signals,
              family,
              new EntryDelayStudy(tape.bars(), tape.atr(), exit, costs.stressed(stress), rules));
        }
      }
    }
  }

  private static void study(
      String key,
      PairedReplay.Tape tape,
      PairedReplay.Window w,
      byte[] signals,
      SetupFamily family,
      EntryDelayStudy sim) {
    var b = tape.bars();
    var groups = new TreeMap<String, CandidateQuality.Bucket>();
    var follow = new BreakoutHold();
    var lo = tape.indicators().lowestBefore(20);
    var hi = tape.indicators().highestBefore(20);
    int first = b.indexAtOrAfter(w.start().getEpochSecond()) - 1;
    for (int i = first; i < signals.length - 1; i++) {
      int d = signals[i];
      if (d == 0) continue;
      long entry = b.openTime(i + 1);
      var trade = sim.replay(entry, d);
      var costs = sim.costs();
      double friction = 2 * (costs.marketFillCost() + costs.fee(b.close(i), false));
      boolean room = movement(b, i + 1, d) >= sim.exit().targetPoints() + friction;
      for (String label :
          List.of(
              "ALL",
              session(Instant.ofEpochSecond(entry)),
              structure(tape.labels(), i),
              room ? "ROOM" : "SHORTFALL")) {
        add(groups, label, trade);
      }
      switch (family) {
        case SWEEP_RECLAIM ->
            add(groups, strongSweep(b, i, d, lo[i], hi[i]) ? "STRONG" : "WEAK", trade);
        case TREND_PULLBACK ->
            add(groups, momentum(b, i, d, tape.atr()[i]) ? "MOMENTUM" : "SLOW", trade);
        case BREAKOUT -> {
          double edge = d > 0 ? hi[i] : lo[i];
          trade
              .filter(t -> t.reason() != SimulatedTrade.Exit.END_OF_DATA)
              .ifPresent(t -> follow.add(t, sim, edge));
        }
        default -> throw new IllegalArgumentException();
      }
    }
    groups.forEach(
        (label, v) -> System.out.println("QUALITY," + key + "," + label + "," + v.csv()));
    if (family == SetupFamily.BREAKOUT) System.out.println("HOLD," + key + "," + follow.csv());
  }

  private static void add(
      Map<String, CandidateQuality.Bucket> groups, String label, Optional<SimulatedTrade> t) {
    groups.computeIfAbsent(label, k -> new CandidateQuality.Bucket()).add(t);
  }
}
