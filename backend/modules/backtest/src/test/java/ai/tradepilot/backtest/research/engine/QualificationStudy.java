package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** ADR 0093. Research-only runner on the test classpath. */
record QualificationStudy(
    String symbol,
    List<Candle> history,
    RegimeLabeller labeller,
    ExitPlan exit,
    CostModel costs,
    TradingRules rules) {
  enum Candidate {
    PULL(SetupFamily.TREND_PULLBACK, Map.of("fast", 9, "slow", 21)),
    BREAK(SetupFamily.BREAKOUT, Map.of("lookback", 20, "trend", 50)),
    SWEEP(SetupFamily.SWEEP_RECLAIM, Map.of("lookback", 20)),
    REVERT(SetupFamily.MEAN_REVERSION, Map.of("level", 30)),
    NONE(null, Map.of());
    final SetupFamily family;
    final Map<String, Integer> params;

    Candidate(SetupFamily family, Map<String, Integer> params) {
      this.family = family;
      this.params = params;
    }

    byte[] signals(PairedReplay.Tape tape) {
      return this == NONE
          ? new byte[tape.labels().length]
          : SetupRules.signals(family, params, tape.indicators());
    }
  }

  record Score(int base, double mean, int stress, double stressed) {
    boolean passes(int minimum) {
      return base >= minimum
          && stress >= minimum
          && Double.isFinite(mean)
          && Double.isFinite(stressed)
          && mean > 0
          && stressed > 0;
    }
  }

  static Candidate choose(Candidate first, Score a, Candidate second, Score b) {
    if (b.passes(30) && (!a.passes(30) || b.stressed() > a.stressed())) return second;
    return a.passes(30) ? first : Candidate.NONE;
  }

  static Candidate confirm(Candidate winner, Score score) {
    return score.passes(15) ? winner : Candidate.NONE;
  }

  static Instant month(int m) {
    return YearMonth.of(2026, m).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  final class Stage {
    final PairedReplay.Window window;
    final PairedReplay.Tape tape;

    Stage(int m) {
      window = new PairedReplay.Window(month(5), month(m), month(m + 1), 3, 3);
      tape = PairedReplay.prepare(symbol, history, window, labeller);
    }

    Score evaluate(String arm, Candidate trend, Candidate range) {
      var signals =
          PairedReplay.select(
              trend.signals(tape), range.signals(tape), tape.labels(), window.stableBars());
      var normal = measure(arm, trend, range, signals, 1);
      var stress = measure(arm, trend, range, signals, 1.5);
      return new Score(normal.trades(), normal.avgR(), stress.trades(), stress.avgR());
    }

    SliceStats measure(
        String arm, Candidate trend, Candidate range, byte[] signals, double factor) {
      var result =
          PairedReplay.run(
              arm,
              String.valueOf(trend.family),
              String.valueOf(range.family),
              signals,
              tape.labels(),
              tape.bars(),
              tape.atr(),
              window,
              exit,
              costs.stressed(factor),
              rules);
      var stats = result.stats();
      System.out.printf(
          Locale.ROOT,
          "STUDY,%s,%s,%s,%s,%s,%.1f,%d,%d,%d,%s,%.5f,%.5f%n",
          symbol,
          window.start(),
          arm,
          trend,
          range,
          factor,
          result.signals(),
          result.censored(),
          stats.trades(),
          stats.trades() == 0 ? "" : Double.toString(stats.avgR()),
          stats.totalR(),
          stats.maxDrawdownR());
      return stats;
    }
  }

  void run() {
    var empty = Candidate.NONE;
    var june = new Stage(6);
    var trend =
        choose(
            Candidate.PULL,
            june.evaluate("select", Candidate.PULL, empty),
            Candidate.BREAK,
            june.evaluate("select", Candidate.BREAK, empty));
    var range =
        choose(
            Candidate.SWEEP,
            june.evaluate("select", empty, Candidate.SWEEP),
            Candidate.REVERT,
            june.evaluate("select", empty, Candidate.REVERT));
    var july = new Stage(7);
    if (trend != empty) trend = confirm(trend, july.evaluate("confirm", trend, empty));
    if (range != empty) range = confirm(range, july.evaluate("confirm", empty, range));
    var august = new Stage(8);
    august.evaluate("stable-playbook-v1", Candidate.PULL, Candidate.SWEEP);
    august.evaluate("qualified", trend, range);
  }
}
