package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;

/**
 * The parts of a trade's signal the manager needs, read once when it first sees the trade open.
 *
 * @param timeframe candle size the signal was made on (time stop and trailing run on it)
 * @param target1 first target (1R)
 * @param atr average true range (14) of the signal candle, {@code null} when not recorded
 * @param breakEvenAtR an adopted strategy's break-even trigger in R (0 for never), {@code null}
 *     when the trading style's own rules made the signal (ADR-0031)
 * @param timeStopBars an adopted strategy's time limit in candles, {@code null} for the standard
 *     plan
 */
public record PlanSeed(
    Timeframe timeframe,
    BigDecimal target1,
    BigDecimal atr,
    BigDecimal breakEvenAtR,
    Integer timeStopBars) {

  /**
   * A seed for the standard plan.
   *
   * @param timeframe candle size of the signal
   * @param target1 first target
   * @param atr ATR of the signal candle, or {@code null}
   */
  public PlanSeed(Timeframe timeframe, BigDecimal target1, BigDecimal atr) {
    this(timeframe, target1, atr, null, null);
  }

  /** Returns {@code true} when an adopted strategy made the signal. */
  public boolean fromStrategy() {
    return timeStopBars != null;
  }
}
