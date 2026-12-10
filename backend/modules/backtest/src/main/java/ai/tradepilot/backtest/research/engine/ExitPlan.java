package ai.tradepilot.backtest.research.engine;

/**
 * How a research trade ends (ADR-0030): a fixed stop and target in price points (how the trader
 * thinks: "gold 10 points, BTC 200 points"), an optional move of the stop to the entry once the
 * trade is {@code breakEvenAtR} in profit, and a time limit.
 *
 * @param stopPoints stop distance from the entry, in points
 * @param targetPoints target distance from the entry, in points
 * @param breakEvenAtR profit in R that moves the stop to the entry; zero for never
 * @param timeStopBars candles after which an open trade is closed at the candle close
 */
public record ExitPlan(
    double stopPoints, double targetPoints, double breakEvenAtR, int timeStopBars) {

  /** Rejects distances and limits that cannot trade. */
  public ExitPlan {
    if (!(stopPoints > 0) || !(targetPoints > 0)) {
      throw new IllegalArgumentException("stop and target must be positive");
    }
    if (breakEvenAtR < 0) {
      throw new IllegalArgumentException("breakEvenAtR must not be negative");
    }
    if (timeStopBars < 1) {
      throw new IllegalArgumentException("timeStopBars must be at least 1");
    }
  }

  /** Reward-to-risk of a full win. */
  public double rewardToRisk() {
    return targetPoints / stopPoints;
  }
}
