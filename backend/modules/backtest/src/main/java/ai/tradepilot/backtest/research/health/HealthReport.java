package ai.tradepilot.backtest.research.health;

import ai.tradepilot.backtest.research.engine.SliceStats;

/**
 * The numbers and words behind one health check (ADR-0067), stored as JSON.
 *
 * @param description the strategy's name and rules in short, for example "Copper Fox: shallow dip
 *     in a trend on 15m candles, stop 8, target 25"; older rows have code words and no name
 * @param last30 replay results of the last 30 days, after costs
 * @param last90 replay results of the last 90 days, after costs
 * @param expectedAvgR what the search measured per trade on unseen months, or {@code null}
 * @param expectedWorstDrawdownR the drawdown the search said was likely at worst, or {@code null}
 * @param reason one plain sentence on the status
 * @param outcome one plain sentence on what was done, or {@code null} when nothing was
 */
public record HealthReport(
    String description,
    SliceStats last30,
    SliceStats last90,
    Double expectedAvgR,
    Double expectedWorstDrawdownR,
    String reason,
    String outcome) {

  /**
   * The same report with what was done.
   *
   * @param text one plain sentence
   * @return a new report
   */
  public HealthReport withOutcome(String text) {
    return new HealthReport(
        description, last30, last90, expectedAvgR, expectedWorstDrawdownR, reason, text);
  }
}
