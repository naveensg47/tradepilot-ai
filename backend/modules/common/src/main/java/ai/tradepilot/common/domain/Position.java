package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * An open position as reported by the exchange.
 *
 * @param symbol instrument symbol
 * @param size signed size in contracts: positive for long, negative for short, zero for flat
 * @param entryPrice average entry price, may be {@code null} when flat
 */
public record Position(String symbol, long size, BigDecimal entryPrice) {

  /** Requires a symbol. */
  public Position {
    Objects.requireNonNull(symbol, "symbol");
  }

  /** Returns {@code true} if the position holds any contracts. */
  public boolean isOpen() {
    return size != 0;
  }

  /** Returns the order side that reduces this position: sell for a long, buy for a short. */
  public OrderSide closingSide() {
    return size > 0 ? OrderSide.SELL : OrderSide.BUY;
  }
}
