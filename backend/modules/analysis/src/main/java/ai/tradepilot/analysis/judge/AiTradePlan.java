package ai.tradepilot.analysis.judge;

/**
 * The prices the AI chose for its own trade plan when it reads the market itself (ADR-0037): a stop
 * beyond the level that proves it wrong, and three targets at the levels it expects price to reach.
 * Code still checks every price before anything trades (side, distance, reward, size).
 *
 * @param stop stop-loss price
 * @param target1 first target: the points the chart surely offers (minimum capturable move)
 * @param target2 second target, or {@code 0} when the AI gave none
 * @param target3 final target, or {@code 0} when the AI gave none
 */
public record AiTradePlan(double stop, double target1, double target2, double target3) {

  /** Rejects a plan without a stop or a first target. */
  public AiTradePlan {
    if (!(stop > 0) || !(target1 > 0)) {
      throw new IllegalArgumentException("an AI plan needs a stop and a first target");
    }
    target2 = target2 > 0 ? target2 : 0;
    target3 = target3 > 0 ? target3 : 0;
  }
}
