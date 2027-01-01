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
 * @param averageFillPrice average price of the filled part, {@code null} until something fills
 * @param commission fees paid so far in quote currency, {@code null} when not reported
 * @param reduceOnly {@code true} if the order can only reduce a position
 * @param stopKind what kind of stop order this is (a bracket child), {@code null} for a plain order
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
    Instant createdAt,
    BigDecimal averageFillPrice,
    BigDecimal commission,
    boolean reduceOnly,
    StopKind stopKind) {

  /**
   * Builds a plain order without fill details, for callers that only know the basics.
   *
   * @return the order with no fill price, commission or stop kind
   */
  public static ExchangeOrder basic(
      long exchangeOrderId,
      String clientOrderId,
      String symbol,
      OrderSide side,
      OrderType type,
      long size,
      long unfilledSize,
      BigDecimal limitPrice,
      OrderState state,
      Instant createdAt) {
    return new ExchangeOrder(
        exchangeOrderId,
        clientOrderId,
        symbol,
        side,
        type,
        size,
        unfilledSize,
        limitPrice,
        state,
        createdAt,
        null,
        null,
        false,
        null);
  }

  /** Returns the contracts filled so far. */
  public long filledSize() {
    return Math.max(0, size - unfilledSize);
  }

  /**
   * Contracts an order on the book still covers. A working order always has some left, so an
   * unfilled size of zero means the exchange did not tell it; the original size counts then.
   *
   * @return contracts left, or zero or less when the exchange told neither size
   */
  public long workingSize() {
    return unfilledSize > 0 ? Math.min(unfilledSize, size) : size;
  }

  /** Returns {@code true} for a stop-loss order (for example the stop of a bracket). */
  public boolean isStopLoss() {
    return stopKind == StopKind.STOP_LOSS;
  }
}
