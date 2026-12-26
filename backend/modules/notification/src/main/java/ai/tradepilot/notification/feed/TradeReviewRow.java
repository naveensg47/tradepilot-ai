package ai.tradepilot.notification.feed;

import java.math.BigDecimal;

/**
 * The AI's review of a trade that just closed (table {@code trade_review}, ADR-0135).
 *
 * @param id row id, the feed's cursor
 * @param symbol instrument
 * @param direction LONG or SHORT
 * @param pnl result after fees
 * @param wentRight what went right
 * @param wentWrong what went wrong
 * @param lesson what the AI takes from it
 */
public record TradeReviewRow(
    long id,
    String symbol,
    String direction,
    BigDecimal pnl,
    String wentRight,
    String wentWrong,
    String lesson) {}
