package ai.tradepilot.api.backtest;

import ai.tradepilot.backtest.BacktestRun;
import ai.tradepilot.backtest.BacktestSource;
import ai.tradepilot.backtest.engine.BacktestMetrics;
import ai.tradepilot.backtest.strategy.StrategyOverrides;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One past backtest in a list.
 *
 * @param id run id
 * @param symbol instrument
 * @param timeframe signal candle size, for example {@code 15m}
 * @param source where ideas came from
 * @param from start of the replay
 * @param to end of the replay
 * @param startingEquity opening balance
 * @param strategyVersionId the rules it used
 * @param overrides "what if" changes, or {@code null} for the live rules
 * @param metrics headline numbers after fees
 * @param durationMs how long it took
 * @param createdAt when it ran
 */
public record BacktestSummaryView(
    long id,
    String symbol,
    String timeframe,
    BacktestSource source,
    Instant from,
    Instant to,
    BigDecimal startingEquity,
    long strategyVersionId,
    StrategyOverrides overrides,
    BacktestMetrics metrics,
    long durationMs,
    Instant createdAt) {

  /**
   * Builds the view.
   *
   * @param run a stored run
   * @return the view
   */
  public static BacktestSummaryView from(BacktestRun run) {
    return new BacktestSummaryView(
        run.id(),
        run.symbol(),
        run.timeframe().code(),
        run.source(),
        run.from(),
        run.to(),
        run.startingEquity(),
        run.strategyVersionId(),
        run.overrides(),
        run.metrics(),
        run.durationMs(),
        run.createdAt());
  }
}
