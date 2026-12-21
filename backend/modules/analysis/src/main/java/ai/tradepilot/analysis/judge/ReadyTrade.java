package ai.tradepilot.analysis.judge;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.util.Objects;

/**
 * A trade the AI expects may set up soon (ADR-0039): enter when the price reaches the trigger, with
 * the AI's own stop and targets. Code arms it, watches every live price and enters the moment the
 * trigger trades, without waiting for the next read; it expires after {@code validMinutes} or once
 * the price reaches the stop first.
 *
 * @param direction long or short
 * @param setupType kind of setup
 * @param conviction 1 (weak) to 5 (very strong) if the trigger trades
 * @param trigger price at which to enter
 * @param stop stop-loss price
 * @param target1 first target
 * @param target2 second target, or {@code 0}
 * @param target3 final target, or {@code 0}
 * @param validMinutes how long the idea holds
 * @param reason why, in one sentence
 * @param style the kind of trade (ADR-0114): scalp, intraday or swing; {@code null} means the
 *     instrument's own trading style
 */
public record ReadyTrade(
    Direction direction,
    SetupType setupType,
    int conviction,
    double trigger,
    double stop,
    double target1,
    double target2,
    double target3,
    int validMinutes,
    String reason,
    TradingStyle style) {

  /** Rejects an inconsistent idea. */
  public ReadyTrade {
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(setupType, "setupType");
    if (setupType == SetupType.NONE) {
      throw new IllegalArgumentException("a ready trade needs a setup type");
    }
    if (!(trigger > 0) || !(stop > 0) || !(target1 > 0)) {
      throw new IllegalArgumentException(
          "a ready trade needs a trigger, a stop and a first target");
    }
    int sign = direction.sign();
    if ((trigger - stop) * sign <= 0 || (target1 - trigger) * sign <= 0) {
      throw new IllegalArgumentException(
          "a ready trade's stop and first target must be on either side of the trigger");
    }
    target2 = target2 > 0 ? target2 : 0;
    target3 = target3 > 0 ? target3 : 0;
    validMinutes = Math.max(5, validMinutes);
    conviction = Math.max(1, Math.min(5, conviction));
    reason = reason == null ? "" : reason.strip();
  }

  /**
   * A ready trade without a trade type: the instrument's own trading style applies.
   *
   * @param direction long or short
   * @param setupType kind of setup
   * @param conviction 1 to 5
   * @param trigger price at which to enter
   * @param stop stop-loss price
   * @param target1 first target
   * @param target2 second target, or {@code 0}
   * @param target3 final target, or {@code 0}
   * @param validMinutes how long the idea holds
   * @param reason why, in one sentence
   */
  public ReadyTrade(
      Direction direction,
      SetupType setupType,
      int conviction,
      double trigger,
      double stop,
      double target1,
      double target2,
      double target3,
      int validMinutes,
      String reason) {
    this(
        direction,
        setupType,
        conviction,
        trigger,
        stop,
        target1,
        target2,
        target3,
        validMinutes,
        reason,
        null);
  }

  /**
   * The prices as the AI's own plan, with its trade type.
   *
   * @return the plan
   */
  public AiTradePlan plan() {
    return new AiTradePlan(stop, target1, target2, target3, style);
  }
}
