package ai.tradepilot.analysis.levels;

import java.util.Objects;

/**
 * The AI's call on one level (ADR-0122): what price does there, how far it then goes, and why. It
 * is written before price arrives, so it can be scored afterwards.
 *
 * @param level the support or resistance price
 * @param expect what price does there
 * @param target the price it should reach next: beyond the level for a break, back on the side
 *     price came from for a turn back or a fake break
 * @param reason why, in one plain sentence
 */
public record LevelCall(double level, LevelBehaviour expect, double target, String reason) {

  /** Rejects a call without usable prices. */
  public LevelCall {
    Objects.requireNonNull(expect, "expect");
    if (!(level > 0) || !(target > 0) || level == target) {
      throw new IllegalArgumentException("a level call needs a level and a different target");
    }
    reason = reason == null ? "" : reason.strip();
  }

  /** {@code true} for a level price reaches from below (resistance), worked out from the target. */
  public boolean fromBelow() {
    return (expect == LevelBehaviour.BREAK) == (target > level);
  }

  /** How many points the call expects from the level. */
  public double points() {
    return Math.abs(target - level);
  }
}
