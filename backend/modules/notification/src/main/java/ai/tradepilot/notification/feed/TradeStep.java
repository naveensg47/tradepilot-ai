package ai.tradepilot.notification.feed;

import ai.tradepilot.signal.basis.StrategyBasis;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One row of {@code trade_event} that may deserve an alert, with the trade it belongs to.
 *
 * @param eventId row id, the feed's cursor
 * @param type step kind: {@code FILLED} (first fill only), {@code PARTIAL_EXIT}, {@code
 *     STOP_RESTORED} or {@code CLOSED}
 * @param detail the step in plain words, as the trading code wrote it
 * @param at when it happened
 * @param tradeId the trade
 * @param symbol instrument
 * @param direction {@code LONG} or {@code SHORT}
 * @param entryPrice average entry fill, {@code null} before the fill
 * @param stopPrice stop-loss on the exchange
 * @param takeProfitPrice final target on the exchange
 * @param filledContracts contracts filled
 * @param riskAmount money lost at the stop before fees, {@code null} when unknown
 * @param exitPrice average exit, {@code null} until closed
 * @param pnl result after fees, {@code null} until closed
 * @param exitReason what closed it, {@code null} until closed
 * @param plan the signal's plan and the AI's reason (ADR-0065), {@code null} when unknown
 */
public record TradeStep(
    long eventId,
    String type,
    String detail,
    Instant at,
    long tradeId,
    String symbol,
    String direction,
    BigDecimal entryPrice,
    BigDecimal stopPrice,
    BigDecimal takeProfitPrice,
    long filledContracts,
    BigDecimal riskAmount,
    BigDecimal exitPrice,
    BigDecimal pnl,
    String exitReason,
    TradePlan plan) {

  /**
   * A step without the plan, as before ADR-0065.
   *
   * @param eventId row id
   * @param type step kind
   * @param detail the step in plain words
   * @param at when it happened
   * @param tradeId the trade
   * @param symbol instrument
   * @param direction LONG or SHORT
   * @param entryPrice average entry fill
   * @param stopPrice stop-loss on the exchange
   * @param takeProfitPrice final target on the exchange
   * @param filledContracts contracts filled
   * @param riskAmount money lost at the stop
   * @param exitPrice average exit
   * @param pnl result after fees
   * @param exitReason what closed it
   */
  public TradeStep(
      long eventId,
      String type,
      String detail,
      Instant at,
      long tradeId,
      String symbol,
      String direction,
      BigDecimal entryPrice,
      BigDecimal stopPrice,
      BigDecimal takeProfitPrice,
      long filledContracts,
      BigDecimal riskAmount,
      BigDecimal exitPrice,
      BigDecimal pnl,
      String exitReason) {
    this(
        eventId,
        type,
        detail,
        at,
        tradeId,
        symbol,
        direction,
        entryPrice,
        stopPrice,
        takeProfitPrice,
        filledContracts,
        riskAmount,
        exitPrice,
        pnl,
        exitReason,
        null);
  }

  /**
   * The step with the strategy its trade is based on.
   *
   * @param basis the strategy, or {@code null} to leave the step as it is
   * @return the step
   */
  public TradeStep withStrategy(StrategyBasis basis) {
    if (basis == null || plan == null) {
      return this;
    }
    TradePlan named =
        new TradePlan(
            plan.target1(),
            plan.target2(),
            plan.target3(),
            plan.reason(),
            plan.openedAt(),
            plan.closedAt(),
            basis.line());
    return new TradeStep(
        eventId,
        type,
        detail,
        at,
        tradeId,
        symbol,
        direction,
        entryPrice,
        stopPrice,
        takeProfitPrice,
        filledContracts,
        riskAmount,
        exitPrice,
        pnl,
        exitReason,
        named);
  }

  /**
   * The plan behind a trade, from its signal and the AI's read.
   *
   * @param target1 first target, or {@code null}
   * @param target2 second target, or {@code null}
   * @param target3 final target, or {@code null}
   * @param reason the AI's one-sentence reason, or {@code null}
   * @param openedAt when the entry filled, or {@code null}
   * @param closedAt when it closed, or {@code null}
   * @param strategy the strategy behind the trade on one line (ADR-0129), or {@code null}
   */
  public record TradePlan(
      BigDecimal target1,
      BigDecimal target2,
      BigDecimal target3,
      String reason,
      Instant openedAt,
      Instant closedAt,
      String strategy) {}
}
