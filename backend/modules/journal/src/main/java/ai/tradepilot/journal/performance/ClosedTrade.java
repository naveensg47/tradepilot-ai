package ai.tradepilot.journal.performance;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One finished trade as the report needs it, read from table {@code trade}.
 *
 * @param id trade id
 * @param symbol instrument, for example {@code BTCUSD}
 * @param direction {@code LONG} or {@code SHORT}
 * @param openedAt when the entry filled
 * @param closedAt when it was closed
 * @param pnl realised result after fees, in the settlement asset
 * @param fees fees paid, or {@code null} when not recorded (R10: unknown, not zero); fees paid, or
 *     zero when unknown
 * @param riskAmount money at risk at entry (entry to stop), or null when not recorded
 * @param equityAtEntry account balance when the trade was opened, or null when not recorded
 * @param regime the kind of market the code's classifier saw when the trade was decided ({@code
 *     TRENDING_UP}, {@code TRENDING_DOWN}, {@code RANGING} or {@code CHAOTIC}), read from the
 *     trade's {@code analysis_run}; null when that read did not record one
 */
public record ClosedTrade(
    long id,
    String symbol,
    String direction,
    Instant openedAt,
    Instant closedAt,
    BigDecimal pnl,
    BigDecimal fees,
    BigDecimal riskAmount,
    BigDecimal equityAtEntry,
    String regime) {

  /**
   * A trade whose market kind is not known. Kept so callers and tests written before the per-side
   * and per-market-kind tables (ADR-0055 amendment 1) keep compiling.
   *
   * @param id trade id
   * @param symbol instrument
   * @param direction {@code LONG} or {@code SHORT}
   * @param openedAt when the entry filled
   * @param closedAt when it was closed
   * @param pnl realised result after fees
   * @param fees fees paid, or null when not recorded
   * @param riskAmount money at risk at entry, or null
   * @param equityAtEntry balance when opened, or null
   */
  public ClosedTrade(
      long id,
      String symbol,
      String direction,
      Instant openedAt,
      Instant closedAt,
      BigDecimal pnl,
      BigDecimal fees,
      BigDecimal riskAmount,
      BigDecimal equityAtEntry) {
    this(id, symbol, direction, openedAt, closedAt, pnl, fees, riskAmount, equityAtEntry, null);
  }

  /** Returns whether the trade made money after fees. A break-even trade is not a win. */
  public boolean win() {
    return pnl.signum() > 0;
  }

  /**
   * Returns the result in R, the risk taken: +2 means it made twice what it risked. Empty when the
   * risk was not recorded.
   */
  public java.util.Optional<Double> resultR() {
    if (riskAmount == null || riskAmount.signum() <= 0) {
      return java.util.Optional.empty();
    }
    return java.util.Optional.of(pnl.doubleValue() / riskAmount.doubleValue());
  }
}
