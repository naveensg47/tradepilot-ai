package ai.tradepilot.signal.reentry;

import ai.tradepilot.common.domain.Direction;
import java.time.Instant;
import java.util.Objects;

/**
 * A trade that ended at its original stop (ADR-0060).
 *
 * @param tradeId the trade
 * @param decisionId the decision it came from
 * @param symbol instrument
 * @param direction the trade's side
 * @param stop the stop that was reached, in the real market's prices
 * @param closedAt when it closed
 */
public record StopOut(
    long tradeId,
    long decisionId,
    String symbol,
    Direction direction,
    double stop,
    Instant closedAt) {

  /** Rejects missing values. */
  public StopOut {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(closedAt, "closedAt");
  }
}
