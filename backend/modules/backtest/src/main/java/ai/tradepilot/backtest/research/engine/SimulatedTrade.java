package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.common.strategy.TimedResult;

/**
 * One trade of a research replay (ADR-0030).
 *
 * @param direction {@code +1} long, {@code -1} short
 * @param entryTime entry time, epoch seconds
 * @param exitTime exit time, epoch seconds
 * @param entryPrice entry price after slippage
 * @param exitPrice exit price after slippage
 * @param r result in R after fees: {@code (points won - fees) / stop distance}
 * @param reason how it ended
 * @param costR what fees, spread, slippage and funding cost the trade, in R (ADR-0067)
 */
public record SimulatedTrade(
    int direction,
    long entryTime,
    long exitTime,
    double entryPrice,
    double exitPrice,
    double r,
    Exit reason,
    double costR)
    implements TimedResult {

  /** How a research trade ended. */
  public enum Exit {
    STOP,
    BREAK_EVEN,
    TARGET,
    TIME,
    END_OF_DATA
  }
}
