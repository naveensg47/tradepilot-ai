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
 * @param signalEntry the signal's entry on the analysed market, {@code null} when unknown; when the
 *     order was moved to the exchange's price (ADR-0034) target 1 moves by the same amount
 * @param target2 the signal's second target, {@code null} when unknown (ADR-0041)
 * @param fixedRulePlan the exit plan of a fixed rule's trade ({@link ExitPlan#MULTI_DAY}, ADR-0130,
 *     or {@link ExitPlan#RANGE_TRIAL}, ADR-0146, or {@link ExitPlan#NEWS_FIRST_MOVE}, ADR-0168, or
 *     {@link ExitPlan#GOLD_NIGHT_RETURN}, ADR-0209), {@code null} for every other trade
 */
public record PlanSeed(
    Timeframe timeframe,
    BigDecimal target1,
    BigDecimal atr,
    BigDecimal breakEvenAtR,
    Integer timeStopBars,
    BigDecimal signalEntry,
    BigDecimal target2,
    ExitPlan fixedRulePlan) {

  /**
   * A seed of any trade but a fixed rule's.
   *
   * @param timeframe candle size of the signal
   * @param target1 first target
   * @param atr ATR of the signal candle, or {@code null}
   * @param breakEvenAtR an adopted strategy's break-even trigger, or {@code null}
   * @param timeStopBars an adopted strategy's time limit, or {@code null}
   * @param signalEntry the signal's entry, or {@code null}
   * @param target2 the signal's second target, or {@code null}
   */
  public PlanSeed(
      Timeframe timeframe,
      BigDecimal target1,
      BigDecimal atr,
      BigDecimal breakEvenAtR,
      Integer timeStopBars,
      BigDecimal signalEntry,
      BigDecimal target2) {
    this(timeframe, target1, atr, breakEvenAtR, timeStopBars, signalEntry, target2, null);
  }

  /**
   * A seed without a second target.
   *
   * @param timeframe candle size of the signal
   * @param target1 first target
   * @param atr ATR of the signal candle, or {@code null}
   * @param breakEvenAtR an adopted strategy's break-even trigger, or {@code null}
   * @param timeStopBars an adopted strategy's time limit, or {@code null}
   * @param signalEntry the signal's entry, or {@code null}
   */
  public PlanSeed(
      Timeframe timeframe,
      BigDecimal target1,
      BigDecimal atr,
      BigDecimal breakEvenAtR,
      Integer timeStopBars,
      BigDecimal signalEntry) {
    this(timeframe, target1, atr, breakEvenAtR, timeStopBars, signalEntry, null);
  }

  /**
   * A seed without the signal's entry.
   *
   * @param timeframe candle size of the signal
   * @param target1 first target
   * @param atr ATR of the signal candle, or {@code null}
   * @param breakEvenAtR an adopted strategy's break-even trigger, or {@code null}
   * @param timeStopBars an adopted strategy's time limit, or {@code null}
   */
  public PlanSeed(
      Timeframe timeframe,
      BigDecimal target1,
      BigDecimal atr,
      BigDecimal breakEvenAtR,
      Integer timeStopBars) {
    this(timeframe, target1, atr, breakEvenAtR, timeStopBars, null, null);
  }

  /**
   * A seed for the standard plan.
   *
   * @param timeframe candle size of the signal
   * @param target1 first target
   * @param atr ATR of the signal candle, or {@code null}
   */
  public PlanSeed(Timeframe timeframe, BigDecimal target1, BigDecimal atr) {
    this(timeframe, target1, atr, null, null, null, null);
  }

  /** Returns {@code true} when an adopted strategy made the signal. */
  public boolean fromStrategy() {
    return timeStopBars != null;
  }

  /**
   * Target 1 moved by the same amount as the order's entry (ADR-0034): the analysed market and the
   * exchange may trade at slightly different prices, and the order was placed at the exchange's.
   *
   * @param plannedEntry the order's entry
   * @return target 1 on the exchange's prices
   */
  public BigDecimal target1For(BigDecimal plannedEntry) {
    if (signalEntry == null || plannedEntry == null) {
      return target1;
    }
    return target1.add(plannedEntry.subtract(signalEntry));
  }

  /**
   * Target 2 moved by the same amount as the order's entry, like {@link #target1For}.
   *
   * @param plannedEntry the order's entry
   * @return target 2 on the exchange's prices, or {@code null} when the signal had none
   */
  public BigDecimal target2For(BigDecimal plannedEntry) {
    if (target2 == null || signalEntry == null || plannedEntry == null) {
      return target2;
    }
    return target2.add(plannedEntry.subtract(signalEntry));
  }
}
