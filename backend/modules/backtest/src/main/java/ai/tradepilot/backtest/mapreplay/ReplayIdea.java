package ai.tradepilot.backtest.mapreplay;

import ai.tradepilot.common.domain.Direction;
import java.time.Instant;
import java.util.Objects;

/**
 * A stored ready trade (table {@code ready_trade}, ADR-0039) as the replay needs it.
 *
 * @param id ready trade id
 * @param symbol instrument
 * @param direction long or short
 * @param setupType kind of setup, as stored
 * @param conviction 1 to 5
 * @param trigger entry trigger price
 * @param stop stop price
 * @param target1 first target
 * @param target2 second target, or {@code 0}
 * @param target3 final target, or {@code 0}
 * @param atr average candle range at the read
 * @param createdAt when it was armed
 * @param expiresAt when it would have run out
 * @param status how it ended live ({@code FIRED}, {@code REPLACED} and so on)
 * @param closedAt when it ended live, or {@code null}
 * @param chased {@code true} when the live no-chase rule dropped it
 */
public record ReplayIdea(
    long id,
    String symbol,
    Direction direction,
    String setupType,
    int conviction,
    double trigger,
    double stop,
    double target1,
    double target2,
    double target3,
    double atr,
    Instant createdAt,
    Instant expiresAt,
    String status,
    Instant closedAt,
    boolean chased) {

  /** Rejects missing values. */
  public ReplayIdea {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(setupType, "setupType");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(expiresAt, "expiresAt");
    Objects.requireNonNull(status, "status");
  }

  /** How the idea ended live, with chased ideas told apart from ideas that ran out of time. */
  public String liveEnd() {
    return chased ? "CHASED" : status;
  }
}
