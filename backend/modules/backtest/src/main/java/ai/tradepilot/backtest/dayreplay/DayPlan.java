package ai.tradepilot.backtest.dayreplay;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.backtest.mapreplay.ReplayIdea;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.basis.StrategyName;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.Objects;

/**
 * One trade-map plan (a stored {@code ready_trade}, ADR-0039) as the day replay shows it.
 *
 * @param id ready trade id
 * @param symbol instrument
 * @param direction long or short
 * @param setupType kind of setup
 * @param conviction 1 to 5
 * @param trigger entry trigger price
 * @param stop stop price
 * @param target1 first target
 * @param target2 second target
 * @param target3 final target
 * @param atr average candle range at the read
 * @param reason the AI's reason in its words
 * @param createdAt when it was armed
 * @param expiresAt when it would run out
 * @param status how it ended ({@code WAITING} while still armed)
 * @param closedAt when it ended, or {@code null}
 * @param closedDetail why it ended, in plain words, or {@code null}
 * @param reEntry {@code true} for a re-entry after a wick stop-out (ADR-0060)
 */
public record DayPlan(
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
    String reason,
    Instant createdAt,
    Instant expiresAt,
    String status,
    Instant closedAt,
    String closedDetail,
    boolean reEntry) {

  /** Requires the fields every plan has. */
  public DayPlan {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(expiresAt, "expiresAt");
    Objects.requireNonNull(status, "status");
    reason = reason == null ? "" : reason;
  }

  /**
   * The plain name of the strategy behind the plan (ADR-0129), sent with the plan.
   *
   * @return the name, or {@code null} when the setup type is unknown
   */
  @JsonProperty("strategy")
  public String strategy() {
    try {
      StrategyName words = setupType == null ? null : StrategyName.of(SetupType.valueOf(setupType));
      return words == null ? null : words.name();
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  /**
   * @return {@code true} when the live price reached the trigger and it became a trade
   */
  public boolean fired() {
    return "FIRED".equals(status);
  }

  /**
   * The plan as the trade-map replay reads it, to ask "what if it had run to expiry".
   *
   * @return the replay idea
   */
  public ReplayIdea idea() {
    boolean chased =
        "EXPIRED".equals(status) && closedDetail != null && closedDetail.contains("not chasing");
    return new ReplayIdea(
        id,
        symbol,
        direction,
        setupType,
        conviction,
        trigger,
        stop,
        target1,
        target2,
        target3,
        atr,
        createdAt,
        expiresAt,
        status,
        closedAt,
        chased);
  }
}
