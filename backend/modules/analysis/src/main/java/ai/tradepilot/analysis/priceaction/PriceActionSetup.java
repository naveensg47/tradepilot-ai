package ai.tradepilot.analysis.priceaction;

import ai.tradepilot.common.domain.Direction;
import java.util.Objects;

/**
 * A trade the chart offers.
 *
 * @param direction long or short
 * @param kind which setup
 * @param stop the price that proves the idea wrong, already beyond the wick or level with a buffer
 * @param target the next strong level in the trade's way, or 0 when the path is clear
 * @param reversal {@code true} when the setup trades against the recent move (a sweep, or a break
 *     that turns the structure), so it may go against the bigger trend
 * @param reason one plain sentence on what the chart shows
 */
public record PriceActionSetup(
    Direction direction,
    PriceActionSetupKind kind,
    double stop,
    double target,
    boolean reversal,
    String reason) {

  /** Validates the fields. */
  public PriceActionSetup {
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(reason, "reason");
    if (!(stop > 0)) {
      throw new IllegalArgumentException("stop must be positive");
    }
  }
}
