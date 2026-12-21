package ai.tradepilot.analysis.judge;

import ai.tradepilot.common.domain.TradingStyle;

/**
 * The prices the AI chose for its own trade plan when it reads the market itself (ADR-0037): a stop
 * beyond the level that proves it wrong, and three targets at the levels it expects price to reach.
 * Code still checks every price before anything trades (side, distance, reward, size).
 *
 * @param stop stop-loss price
 * @param target1 first target: the points the chart surely offers (minimum capturable move)
 * @param target2 second target, or {@code 0} when the AI gave none
 * @param target3 final target, or {@code 0} when the AI gave none
 * @param style the kind of trade the AI planned (ADR-0114): a scalp, an intraday trade or a swing;
 *     {@code null} when it did not say, which means the instrument's own trading style
 */
public record AiTradePlan(
    double stop, double target1, double target2, double target3, TradingStyle style) {

  /** Rejects a plan without a stop or a first target. */
  public AiTradePlan {
    if (!(stop > 0) || !(target1 > 0)) {
      throw new IllegalArgumentException("an AI plan needs a stop and a first target");
    }
    target2 = target2 > 0 ? target2 : 0;
    target3 = target3 > 0 ? target3 : 0;
  }

  /**
   * A plan without a trade type: the instrument's own trading style applies.
   *
   * @param stop stop-loss price
   * @param target1 first target
   * @param target2 second target, or {@code 0}
   * @param target3 final target, or {@code 0}
   */
  public AiTradePlan(double stop, double target1, double target2, double target3) {
    this(stop, target1, target2, target3, null);
  }
}
