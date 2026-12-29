package ai.tradepilot.backtest.aitest;

import ai.tradepilot.common.domain.Direction;
import java.time.Instant;

/**
 * One trade the AI planned at a past moment, next to random entries of the same size (ADR-0137).
 *
 * @param direction buy or sell
 * @param waiting {@code true} for a trade that waited for its price
 * @param enteredAt when the entry came
 * @param entry entry price
 * @param stop stop that would have been traded
 * @param target first target that would have been traded
 * @param end TARGET, STOP or TIME
 * @param netR result after costs, in multiples of the risk
 * @param chanceNetR average result of random entries on the same side with the same distances
 * @param chanceWon share of those random entries that reached the target, 0 to 1
 */
public record TradeScore(
    Direction direction,
    boolean waiting,
    Instant enteredAt,
    double entry,
    double stop,
    double target,
    String end,
    double netR,
    double chanceNetR,
    double chanceWon) {

  /** Whether the first target came first. */
  public boolean won() {
    return TradeFollower.End.TARGET.name().equals(end);
  }
}
