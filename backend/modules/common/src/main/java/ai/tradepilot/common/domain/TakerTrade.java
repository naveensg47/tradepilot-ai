package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One trade on the exchange's public tape, with the side that pushed it: the taker, who crossed the
 * spread because they wanted in now (ADR-0079). A taker buy lifts the price, a taker sell pushes it
 * down, so the share of each over a few minutes shows who is in control.
 *
 * @param symbol instrument
 * @param price trade price
 * @param size trade size in contracts
 * @param side who pushed it: {@link Side#BUY} when the buyer was the taker
 * @param at exchange time of the trade
 */
public record TakerTrade(String symbol, BigDecimal price, BigDecimal size, Side side, Instant at) {

  /** Requires every field and a positive size. */
  public TakerTrade {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(price, "price");
    Objects.requireNonNull(size, "size");
    Objects.requireNonNull(side, "side");
    Objects.requireNonNull(at, "at");
    if (size.signum() <= 0) {
      throw new IllegalArgumentException("size must be positive");
    }
  }

  /** The side that crossed the spread. */
  public enum Side {
    /** The buyer was the taker: buying pressure. */
    BUY,
    /** The seller was the taker: selling pressure. */
    SELL
  }
}
