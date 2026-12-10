package ai.tradepilot.backtest.research.search;

/**
 * One point of a strategy's running total in R, for the chart.
 *
 * @param t time, epoch seconds
 * @param r running total in R after fees
 */
public record CurvePoint(long t, double r) {}
