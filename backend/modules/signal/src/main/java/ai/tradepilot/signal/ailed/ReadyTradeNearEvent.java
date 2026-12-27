package ai.tradepilot.signal.ailed;

import java.time.Instant;

/**
 * Published when the live price comes near a waiting trade's trigger (ADR-0152). The notification
 * module turns it into a Telegram heads-up; nothing in trading listens to it.
 *
 * @param trade the waiting trade
 * @param price the live price
 * @param at when
 */
public record ReadyTradeNearEvent(ArmedTrade trade, double price, Instant at) {

  /**
   * @return how far the price still is from the trigger, in points
   */
  public double pointsAway() {
    return Math.abs(trade.idea().trigger() - price);
  }
}
