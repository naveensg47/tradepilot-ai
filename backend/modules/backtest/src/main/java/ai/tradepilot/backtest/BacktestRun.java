package ai.tradepilot.backtest;

import ai.tradepilot.backtest.engine.BacktestMetrics;
import ai.tradepilot.backtest.engine.BacktestResult;
import ai.tradepilot.backtest.strategy.StrategyOverrides;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Table {@code backtest_run}: why it exists: a backtest is the evidence for changing a rule or
 * going live, so each run is kept with the exact rules, range and balance it used and can be
 * reopened and compared later instead of re-run (ADR-0027).
 *
 * @param id row id, {@code null} before it is saved
 * @param userId who ran it
 * @param strategyVersionId the rules it used
 * @param symbol instrument
 * @param timeframe signal candle size
 * @param source where ideas came from
 * @param from start of the replay
 * @param to end of the replay
 * @param startingEquity opening balance
 * @param overrides "what if" changes, or {@code null}
 * @param metrics headline numbers
 * @param result trades, curve and skip counts; {@code null} in lists, where only the summary is
 *     read
 * @param durationMs how long the replay took
 * @param createdAt when it ran
 */
public record BacktestRun(
    Long id,
    UUID userId,
    long strategyVersionId,
    String symbol,
    Timeframe timeframe,
    BacktestSource source,
    Instant from,
    Instant to,
    BigDecimal startingEquity,
    StrategyOverrides overrides,
    BacktestMetrics metrics,
    BacktestResult result,
    long durationMs,
    Instant createdAt) {

  /**
   * The saved copy.
   *
   * @param newId the generated id
   * @return this run with its id
   */
  public BacktestRun withId(long newId) {
    return new BacktestRun(
        newId,
        userId,
        strategyVersionId,
        symbol,
        timeframe,
        source,
        from,
        to,
        startingEquity,
        overrides,
        metrics,
        result,
        durationMs,
        createdAt);
  }
}
