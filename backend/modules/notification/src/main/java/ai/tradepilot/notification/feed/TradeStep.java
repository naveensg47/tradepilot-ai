package ai.tradepilot.notification.feed;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One row of {@code trade_event} that may deserve an alert, with the trade it belongs to.
 *
 * @param eventId row id, the feed's cursor
 * @param type step kind: {@code FILLED} (first fill only), {@code PARTIAL_EXIT} or {@code CLOSED}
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
    String exitReason) {}
