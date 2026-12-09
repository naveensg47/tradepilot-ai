package ai.tradepilot.api.backtest;

import ai.tradepilot.backtest.BacktestRun;
import ai.tradepilot.backtest.engine.BacktestResult;
import ai.tradepilot.backtest.strategy.StrategyVersion;

/**
 * One backtest with every trade, the balance curve and the rules it used.
 *
 * @param summary the headline
 * @param result trades, curve, ideas and skips
 * @param strategy the rules, or {@code null} if the version is missing
 */
public record BacktestDetailView(
    BacktestSummaryView summary, BacktestResult result, StrategyVersionView strategy) {

  /**
   * Builds the view.
   *
   * @param run a stored run with its result
   * @param version its strategy version, or {@code null}
   * @return the view
   */
  public static BacktestDetailView from(BacktestRun run, StrategyVersion version) {
    return new BacktestDetailView(
        BacktestSummaryView.from(run),
        run.result(),
        version == null ? null : StrategyVersionView.from(version));
  }
}
