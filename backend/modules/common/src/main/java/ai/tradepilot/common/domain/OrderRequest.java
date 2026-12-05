package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Exchange-neutral request to place an order, optionally with attached bracket stop-loss and
 * take-profit levels.
 *
 * <p>The {@code clientOrderId} must be deterministic for a given intent (see TDD 10.2) so that a
 * retried request can be recognised instead of placing a duplicate trade.
 *
 * @param symbol instrument symbol
 * @param side buy or sell
 * @param type limit or market
 * @param size quantity in whole contracts, must be positive
 * @param limitPrice limit price; required for {@link OrderType#LIMIT}, ignored otherwise
 * @param clientOrderId idempotency key, at most {@value #MAX_CLIENT_ORDER_ID_LENGTH} characters
 * @param stopLossPrice optional bracket stop-loss trigger price
 * @param takeProfitPrice optional bracket take-profit trigger price
 * @param reduceOnly {@code true} if the order may only reduce an existing position
 */
public record OrderRequest(
    String symbol,
    OrderSide side,
    OrderType type,
    long size,
    BigDecimal limitPrice,
    String clientOrderId,
    BigDecimal stopLossPrice,
    BigDecimal takeProfitPrice,
    boolean reduceOnly) {

  /** Longest client order id accepted by Delta Exchange. */
  public static final int MAX_CLIENT_ORDER_ID_LENGTH = 32;

  /** Validates the request so that malformed orders never reach an exchange adapter. */
  public OrderRequest {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(side, "side");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(clientOrderId, "clientOrderId");
    if (size <= 0) {
      throw new IllegalArgumentException("size must be positive, was " + size);
    }
    if (type == OrderType.LIMIT && (limitPrice == null || limitPrice.signum() <= 0)) {
      throw new IllegalArgumentException("LIMIT order requires a positive limitPrice");
    }
    if (clientOrderId.isBlank() || clientOrderId.length() > MAX_CLIENT_ORDER_ID_LENGTH) {
      throw new IllegalArgumentException(
          "clientOrderId must be 1-%d characters".formatted(MAX_CLIENT_ORDER_ID_LENGTH));
    }
  }

  /** Returns {@code true} if a bracket stop-loss or take-profit is attached. */
  public boolean hasBracket() {
    return stopLossPrice != null || takeProfitPrice != null;
  }
}
