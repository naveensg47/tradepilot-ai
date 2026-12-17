package ai.tradepilot.journal.execution;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * How well the autopilot's orders turned plans into fills over a period (ADR-0063, Phase A).
 *
 * <p>Slippage is the fill price minus the planned entry, in the trade's losing direction: a
 * positive number means a worse price than planned, a negative one a better price. Slippage in
 * points is only compared within one instrument; across instruments it is shown in R (slippage
 * divided by the planned distance to the stop).
 *
 * @param since start of the period, or {@code null} for all time
 * @param sent orders saved and sent (or stopped just before sending)
 * @param rejected orders refused by Delta or by a last check before sending
 * @param filled entries that filled, fully or partly
 * @param unfilled entries that expired or were cancelled with nothing filled
 * @param pending entries still waiting for a fill or an answer
 * @param fillRatePct filled out of filled plus unfilled, or {@code null} when none resolved
 * @param averageSlippageR average slippage of filled entries in R, or {@code null}
 * @param betterOrEqualPct share of filled entries at the planned price or better, or {@code null}
 * @param signalToSendMedianSeconds median seconds from the signal to the order, or {@code null}
 * @param signalToSendP90Seconds 90th percentile of the same, or {@code null}
 * @param sendToFillMedianSeconds median seconds from the order to the fill being seen, or {@code
 *     null}; reconciliation sees fills every ~20 s, so this is accurate to about that
 * @param sendToFillP90Seconds 90th percentile of the same, or {@code null}
 * @param totalFees fees of the period's closed trades
 * @param averageFeesR average fees per closed trade as a share of the money risked, or {@code null}
 * @param topRejectReasons the most common reasons orders were not placed, most frequent first
 * @param bySymbol the same numbers per instrument, with slippage in points
 * @param bySource the same numbers for trade-map entries and for reads that entered at once
 * @param recent the newest orders, newest first, at most {@link
 *     ExecutionQualityCalculator#RECENT_ROWS}
 * @param mode the account's trading mode now, {@code PAPER} or {@code EXCHANGE} (R10): this report
 *     covers exchange orders only
 * @param ordersApplicable {@code false} when the account is in paper mode and sent no order in the
 *     period: paper mode sends none, so "0 sent" would read as a failure; show "not applicable"
 * @param feesUnknown closed trades whose fees were not known; {@code totalFees} and {@code
 *     averageFeesR} leave them out instead of counting them as zero
 * @param filledFromEarlier entries filled in this period from orders sent before it; they count in
 *     the period they were sent, this links them to the later one
 */
public record ExecutionQualityReport(
    Instant since,
    int sent,
    int rejected,
    int filled,
    int unfilled,
    int pending,
    Double fillRatePct,
    Double averageSlippageR,
    Double betterOrEqualPct,
    Long signalToSendMedianSeconds,
    Long signalToSendP90Seconds,
    Long sendToFillMedianSeconds,
    Long sendToFillP90Seconds,
    BigDecimal totalFees,
    Double averageFeesR,
    List<Reason> topRejectReasons,
    List<Line> bySymbol,
    List<Line> bySource,
    List<Order> recent,
    String mode,
    boolean ordersApplicable,
    int feesUnknown,
    int filledFromEarlier) {

  /** Copies the lists. */
  public ExecutionQualityReport {
    topRejectReasons = List.copyOf(topRejectReasons);
    bySymbol = List.copyOf(bySymbol);
    bySource = List.copyOf(bySource);
    recent = List.copyOf(recent);
  }

  /**
   * A reason orders were not placed.
   *
   * @param reason the stored reason, in plain words
   * @param count how many orders it stopped
   */
  public record Reason(String reason, int count) {}

  /**
   * One group's numbers.
   *
   * @param key instrument symbol, or {@code READY_TRADE} / {@code READ} for the source split
   * @param sent orders sent
   * @param filled entries filled
   * @param unfilled entries that expired or were cancelled unfilled
   * @param rejected orders refused
   * @param fillRatePct filled out of filled plus unfilled, or {@code null}
   * @param averageSlippagePoints average slippage in points, or {@code null} (symbol lines only)
   * @param medianSlippagePoints median slippage in points, or {@code null} (symbol lines only)
   * @param worstSlippagePoints largest slippage against the trade, or {@code null} (symbol lines
   *     only)
   * @param averageSlippageR average slippage in R, or {@code null}
   */
  public record Line(
      String key,
      int sent,
      int filled,
      int unfilled,
      int rejected,
      Double fillRatePct,
      Double averageSlippagePoints,
      Double medianSlippagePoints,
      Double worstSlippagePoints,
      Double averageSlippageR) {}

  /**
   * One order, for the detail table.
   *
   * @param tradeId trade id
   * @param symbol instrument
   * @param source {@code READY_TRADE} or {@code READ}
   * @param status the trade's status
   * @param sentAt when the order was sent
   * @param plannedEntry the entry price asked for
   * @param entryPrice the fill price, or {@code null}
   * @param slippagePoints slippage in points, or {@code null}
   * @param slippageR slippage in R, or {@code null}
   * @param signalToSendSeconds seconds from the signal to the order, or {@code null}
   * @param sendToFillSeconds seconds from the order to the fill being seen, or {@code null}
   * @param note why it was rejected or closed, or {@code null}
   */
  public record Order(
      long tradeId,
      String symbol,
      String source,
      String status,
      Instant sentAt,
      BigDecimal plannedEntry,
      BigDecimal entryPrice,
      Double slippagePoints,
      Double slippageR,
      Long signalToSendSeconds,
      Long sendToFillSeconds,
      String note) {}
}
