package ai.tradepilot.backtest.pastday;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Duration;
import java.time.Instant;

/**
 * A trade the user placed while a hidden past day was playing (ADR-0202).
 *
 * @param at the day's time when it was placed
 * @param type kind of trade
 * @param side {@code BUY} or {@code SELL}
 * @param stop price that ends it with a loss
 * @param target price that ends it with a win
 * @param closeAt the day's time when the user closed it by hand, or {@code null}
 */
public record PlayerOrder(
    Instant at, TradingStyle type, Side side, double stop, double target, Instant closeAt) {

  /** Which way the price should go. */
  public enum Side {
    /** Up. */
    BUY,
    /** Down. */
    SELL
  }

  /** Rejects an order that could not have been placed. */
  public PlayerOrder {
    if (at == null || type == null || side == null) {
      throw new IllegalArgumentException("An order needs a time, a kind and a side.");
    }
    if (!(stop > 0) || !(target > 0) || (side == Side.BUY ? stop >= target : stop <= target)) {
      throw new IllegalArgumentException("The stop-loss and the target are on the wrong sides.");
    }
    if (closeAt != null && closeAt.isBefore(at)) {
      throw new IllegalArgumentException("A trade cannot be closed before it is opened.");
    }
  }

  /**
   * How long the user let it run.
   *
   * @param opened when it was opened
   * @return the time until the user closed it, or empty when that was left to stop and target
   */
  java.util.Optional<Duration> heldFrom(Instant opened) {
    return java.util.Optional.ofNullable(closeAt).map(end -> Duration.between(opened, end));
  }
}
