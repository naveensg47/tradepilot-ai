package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.SignalSettings;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Offline reproducible ADR-0092 comparison. No service startup, credentials or network. */
public final class PairedReplayCli {
  private PairedReplayCli() {}

  public static void main(String[] args) throws Exception {
    if (args.length != 1
        && !(args.length == 2
            && List.of(
                    "structure",
                    "qualification",
                    "location",
                    "specialized",
                    "candidates",
                    "watch",
                    "context",
                    "feasibility",
                    "quality")
                .contains(args[1])))
      throw new IllegalArgumentException("Supply a path to a local research CSV");
    var history =
        Files.readAllLines(Path.of(args[0])).stream()
            .map(PairedReplayCli::parse)
            .collect(Collectors.groupingBy(Candle::symbol));
    var labeller =
        new RegimeLabeller(
            IndicatorSettings.defaults(),
            new RegimeClassifier(RegimeSettings.defaults()),
            SignalSettings.defaults());
    for (String symbol : List.of("BTCUSD", "XAUTUSD")) {
      boolean gold = symbol.equals("XAUTUSD");
      double tick = gold ? .01 : .5;
      var costs =
          new CostModel(
              gold ? .0001 : .0002,
              gold ? .0001 : .0005,
              .18,
              tick,
              gold ? .1 : 1,
              .05,
              tick,
              FundingRates.flat(.0001, 28800));
      var rules = new TradingRules(4, 1, 2, 3600, ZoneId.of("Asia/Kolkata"), gold);
      var exit = new ExitPlan(gold ? 8 : 150, gold ? 10 : 200, 0, 12);
      if (args.length == 2 && "structure".equals(args[1])) {
        StructureWalk.report(symbol, history.get(symbol), labeller, exit, costs, rules, tick);
        continue;
      }
      if (args.length == 2 && List.of("quality", "feasibility").contains(args[1])) {
        OpportunityQuality.report(
            symbol,
            history.get(symbol),
            labeller,
            exit,
            costs,
            rules,
            "feasibility".equals(args[1]));
        continue;
      }
      if (args.length == 2 && "specialized".equals(args[1])) {
        InstrumentPlaybooks.report(symbol, history.get(symbol), labeller, exit, costs, rules);
        continue;
      }
      if (args.length == 2 && "location".equals(args[1])) {
        EntryLocationStudy.report(symbol, history.get(symbol), labeller, exit, costs, rules);
        continue;
      }
      if (args.length == 2 && "qualification".equals(args[1])) {
        new QualificationStudy(symbol, history.get(symbol), labeller, exit, costs, rules).run();
        continue;
      }
      for (boolean holdout : new boolean[] {false, true}) {
        var w =
            new PairedReplay.Window(
                Instant.parse("2026-09-01T00:00:00Z"),
                Instant.parse(holdout ? "2026-11-01T00:00:00Z" : "2026-10-01T00:00:00Z"),
                Instant.parse(holdout ? "2026-12-01T00:00:00Z" : "2026-11-01T00:00:00Z"),
                3,
                3);
        var tape = PairedReplay.prepare(symbol, history.get(symbol), w, labeller);
        var bars = tape.bars();
        var signals = PairedReplay.signals(tape, w);
        for (double stress : new double[] {1, 1.5}) {
          if (args.length == 2) {
            if ("context".equals(args[1])) {
              ContextPaths.report(
                  symbol, tape, signals, w, exit, costs.stressed(stress), rules, stress);
              continue;
            }
            if ("watch".equals(args[1])) {
              SweepWatch.report(symbol, tape, w, exit, costs.stressed(stress), rules, stress);
              continue;
            }
            CandidateQuality.report(symbol, tape, w, exit, costs.stressed(stress), rules, stress);
            continue;
          }
          var result = PairedReplay.evaluate(tape, signals, w, exit, costs.stressed(stress), rules);
          RegimeDirection.study(
              symbol, tape, w, exit, costs.stressed(stress), rules, result, stress);
          for (var arm : List.of(result.reference(), result.challenger())) {
            var s = arm.stats();
            String key = symbol + "," + w.start() + "," + stress + "," + arm.version();
            EntryDelayStudy.report(key, arm, bars, exit, costs.stressed(stress), rules);
            EntryExcursions.report(key, arm, bars, exit, costs.stressed(stress));
            System.out.printf(
                Locale.ROOT,
                "RESULT,%s,%d,%d,%d,%.2f,%.4f,%.3f,%.3f,%s%n",
                key,
                arm.signals(),
                arm.censored(),
                s.trades(),
                s.winRatePct(),
                s.avgR(),
                s.totalR(),
                s.maxDrawdownR(),
                s.profitFactor());
            ReplayAttribution.report(key, arm, exit.stopPoints(), costs.stressed(stress));
            for (var o : arm.resolved()) {
              var t = o.trade();
              int h = Instant.ofEpochSecond(t.entryTime()).atZone(ZoneId.of("UTC")).getHour();
              String session = h < 8 ? "00-08" : h < 16 ? "08-16" : "16-24";
              System.out.printf(
                  Locale.ROOT,
                  "TRADE,%s,%d,%s,%s,%s,%d,%d,%.9f,%.9f,%s%n",
                  key,
                  t.direction(),
                  o.family(),
                  o.regime(),
                  session,
                  t.entryTime(),
                  t.exitTime(),
                  t.r(),
                  t.costR(),
                  t.reason());
            }
          }
          var protectedResult =
              PairedReplay.compare(
                  symbol,
                  history.get(symbol),
                  w,
                  labeller,
                  HalfwayStudy.protect(exit),
                  costs.stressed(stress),
                  rules);
          String prefix = symbol + "," + w.start() + "," + stress;
          HalfwayStudy.report(prefix, result.reference(), protectedResult.reference());
          HalfwayStudy.report(prefix, result.challenger(), protectedResult.challenger());
        }
      }
    }
  }

  private static Candle parse(String line) {
    var a = line.split(",", -1);
    if (a.length != 7)
      throw new IllegalArgumentException("Expected symbol,epoch second,open,high,low,close,volume");
    return new Candle(
        a[0],
        Timeframe.M5,
        Instant.ofEpochSecond(Long.parseLong(a[1])),
        new BigDecimal(a[2]),
        new BigDecimal(a[3]),
        new BigDecimal(a[4]),
        new BigDecimal(a[5]),
        new BigDecimal(a[6]));
  }
}
