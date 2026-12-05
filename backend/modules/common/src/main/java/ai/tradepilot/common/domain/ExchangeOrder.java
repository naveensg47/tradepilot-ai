package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An order as reported by the exchange.
 *
 * @param exchangeOrderId exchange-assigned order id
 * @param clientOrderId idempotency key supplied when the order was placed, may be {@code null}
 * @param symbol instrument symbol
 * @param side buy or sell
 * @param type limit or market
 * @param size original size in contracts
 * @param unfilledSize contracts not yet filled
 * @param limitPrice limit price, {@code null} for market orders
 * @param state normalised lifecycle state
 * @param createdAt exchange creation time, may be {@code null}
 */
public record ExchangeOrder(
    long exchangeOrderId,
    String clientOrderId,
    String symbol,
    OrderSide side,
    OrderType type,
    long size,
    long unfilledSize,
    BigDecimal limitPrice,
    OrderState state,
    Instant createdAt) {}
