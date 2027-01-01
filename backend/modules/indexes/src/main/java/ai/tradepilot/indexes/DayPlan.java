package ai.tradepilot.indexes;

import java.time.Instant;
import java.util.Objects;

/**
 * A trade on an index that someone else than the rules asked for, for example the AI on a replayed
 * day (ADR-0200). Prices are index prices; the app picks the options.
 *
 * @param at the moment it was decided on
 * @param type kind of trade
 * @param side which way the index should go
 * @param stop index price that proves it wrong
 * @param target index price it should reach
 * @param reason why, in plain words
 * @param closeAt when its owner closes it by hand, or {@code null} to leave it to stop and target
 */
public record DayPlan(
    Instant at,
    PaperType type,
    Side side,
    double stop,
    double target,
    String reason,
    Instant closeAt) {

  /** Rejects a plan without its parts. */
  public DayPlan {
    Objects.requireNonNull(at, "at");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(side, "side");
    Objects.requireNonNull(reason, "reason");
  }

  /**
   * A plan that is left to its stop and target.
   *
   * @param at the moment it was decided on
   * @param type kind of trade
   * @param side which way the index should go
   * @param stop index price that proves it wrong
   * @param target index price it should reach
   * @param reason why, in plain words
   */
  public DayPlan(Instant at, PaperType type, Side side, double stop, double target, String reason) {
    this(at, type, side, stop, target, reason, null);
  }
}
