package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One fill as the exchange booked it: contracts that really changed hands at one price. An order
 * can fill in several steps, and a stop order can fill for fewer contracts than its size, so fills
 * are the surest record of what a trade paid and got (ADR-0154).
 *
 * @param orderId exchange id of the order that filled
 * @param symbol instrument symbol
 * @param side buy or sell
 * @param size contracts filled
 * @param price fill price
 * @param at when it filled, by the exchange's clock
 */
public record OrderFill(
    long orderId, String symbol, OrderSide side, long size, BigDecimal price, Instant at) {}
