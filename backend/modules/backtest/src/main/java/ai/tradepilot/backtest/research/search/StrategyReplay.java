package ai.tradepilot.backtest.research.search;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.engine.ExitPlan;
import ai.tradepilot.backtest.research.engine.FastSimulator;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/**
 * Replays one found strategy on the newest candles as the autopilot would run it: full costs, the
 * account's limits, and only in the markets it trades in. Shared by the daily health check
 * (ADR-0067) and the test of the AI's veto (ADR-0142).
 */
public final class StrategyReplay {

  private StrategyReplay() {}

  /**
   * Replays a strategy.
   *
   * @param inputs candles, labels, costs and rules
   * @param strategy the strategy
   * @param limits the account's limits
   * @param days days back from now
   * @param progress progress lines
   * @return its trades, oldest first; empty when too few candles are stored
   */
  public static List<SimulatedTrade> trades(
      ResearchInputs inputs,
      AdoptedStrategy strategy,
      DisciplineSettings limits,
      int days,
      Consumer<String> progress) {
    return tradesSince(inputs, strategy, limits, days, Instant.EPOCH, progress);
  }

  /**
   * Replays a strategy as if it was switched on at a given time (ADR-0148): only candles that close
   * after it may signal, and no earlier trade or loss is in the way.
   *
   * @param inputs candles, labels, costs and rules
   * @param strategy the strategy
   * @param limits the account's limits
   * @param days days back from now; must reach back past {@code since}
   * @param since when it was switched on
   * @param progress progress lines
   * @return its trades, oldest first; empty when too few candles are stored
   */
  public static List<SimulatedTrade> tradesSince(
      ResearchInputs inputs,
      AdoptedStrategy strategy,
      DisciplineSettings limits,
      int days,
      Instant since,
      Consumer<String> progress) {
    String symbol = strategy.symbol();
    inputs.ensureHistory(symbol, strategy.timeframe(), days, progress);
    ResearchInputs.Labelled history = inputs.labelled(symbol, strategy.timeframe(), days, progress);
    Bars bars = history.bars();
    if (bars.size() <= StrategySearch.WARM_UP) {
      return List.of();
    }
    IndicatorCache ind = new IndicatorCache(bars);
    byte[] raw = SetupRules.signals(strategy.family(), strategy.params(), ind);
    byte[] signals =
        strategy.isPlaybookPart()
            ? RegimeLabels.mask(
                raw, history.labels(), strategy.regime(), strategy.withTrendOnly(), (byte) 1)
            : RegimeLabels.calmOnly(raw, history.labels());
    for (int i = 0; i < signals.length && bars.closeTime(i) <= since.getEpochSecond(); i++) {
      signals[i] = 0;
    }
    ExitPlan exit =
        new ExitPlan(
            strategy.stopPoints().doubleValue(),
            strategy.targetPoints().doubleValue(),
            strategy.breakEvenAtR().doubleValue(),
            strategy.timeStopBars());
    return FastSimulator.run(
        bars,
        signals,
        new ExitPlan[] {exit},
        inputs.costs(symbol, days, progress),
        inputs.rules(symbol, limits),
        StrategySearch.WARM_UP,
        ind.atr());
  }
}
