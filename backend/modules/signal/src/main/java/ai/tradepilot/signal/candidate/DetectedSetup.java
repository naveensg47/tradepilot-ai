package ai.tradepilot.signal.candidate;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import java.util.Objects;

/**
 * A pattern code recognised at a candle close.
 *
 * @param direction the direction the pattern points to
 * @param setupType which pattern
 * @param reason one plain line on what code saw
 */
public record DetectedSetup(Direction direction, SetupType setupType, String reason) {

  /** Validates the fields. */
  public DetectedSetup {
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(setupType, "setupType");
    Objects.requireNonNull(reason, "reason");
  }
}
