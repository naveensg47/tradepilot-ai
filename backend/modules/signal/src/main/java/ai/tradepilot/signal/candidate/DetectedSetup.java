package ai.tradepilot.signal.candidate;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.common.domain.Direction;
import java.util.Objects;

/**
 * A pattern code recognised at a candle close.
 *
 * @param direction the direction the pattern points to
 * @param setupType which pattern
 * @param reason one plain line on what code saw
 * @param priceAction the price action setup behind it, with its own stop and target (ADR-0035), or
 *     {@code null} for an indicator setup (ADR-0029)
 */
public record DetectedSetup(
    Direction direction, SetupType setupType, String reason, PriceActionSetup priceAction) {

  /** Validates the fields. */
  public DetectedSetup {
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(setupType, "setupType");
    Objects.requireNonNull(reason, "reason");
  }

  /**
   * An indicator setup (ADR-0029), whose stop and targets come from the style's rules.
   *
   * @param direction the direction
   * @param setupType which pattern
   * @param reason one plain line on what code saw
   */
  public DetectedSetup(Direction direction, SetupType setupType, String reason) {
    this(direction, setupType, reason, null);
  }

  /**
   * A price action setup (ADR-0035).
   *
   * @param setup what the price action reader found
   * @return the setup as a candidate
   */
  public static DetectedSetup of(PriceActionSetup setup) {
    SetupType type =
        switch (setup.kind()) {
          case LIQUIDITY_SWEEP -> SetupType.LIQUIDITY_SWEEP;
          case BREAK_RETEST -> SetupType.BREAK_RETEST;
          case MOMENTUM_BREAK -> SetupType.BREAKOUT;
          case TREND_CONTINUATION -> SetupType.TREND_PULLBACK;
        };
    return new DetectedSetup(setup.direction(), type, setup.reason(), setup);
  }
}
