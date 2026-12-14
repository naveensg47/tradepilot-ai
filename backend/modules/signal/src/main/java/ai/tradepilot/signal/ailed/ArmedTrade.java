package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.ReadyTrade;
import java.time.Instant;
import java.util.Objects;

/**
 * A ready trade code is watching (ADR-0039).
 *
 * @param id database id, or {@code null} before it is stored
 * @param symbol instrument
 * @param sourceDecisionId the read that made it
 * @param idea the AI's ready trade
 * @param conviction the read's conviction, carried to the signal
 * @param atr average candle range at the read, for the stop checks when it fires
 * @param priceAtArming the price when armed, which tells the way to the trigger
 * @param createdAt when armed
 * @param expiresAt when the idea runs out
 */
public record ArmedTrade(
    Long id,
    String symbol,
    long sourceDecisionId,
    ReadyTrade idea,
    int conviction,
    double atr,
    double priceAtArming,
    Instant createdAt,
    Instant expiresAt) {

  /** Rejects missing values. */
  /** Share of the trigger-to-TP1 distance past which entering counts as chasing (ADR-0061). */
  public static final double CHASE_SHARE = 1.0 / 3.0;

  public ArmedTrade {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(idea, "idea");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(expiresAt, "expiresAt");
  }

  /**
   * Copy with the database id.
   *
   * @param newId the id
   * @return the copy
   */
  public ArmedTrade withId(long newId) {
    return new ArmedTrade(
        newId,
        symbol,
        sourceDecisionId,
        idea,
        conviction,
        atr,
        priceAtArming,
        createdAt,
        expiresAt);
  }

  /**
   * {@code true} once the price has reached the trigger: a trigger above the arming price fires
   * when the price rises to it, one below when it falls to it.
   *
   * @param price the live price
   * @return whether to enter
   */
  public boolean triggeredBy(double price) {
    return idea.trigger() >= priceAtArming ? price >= idea.trigger() : price <= idea.trigger();
  }

  /**
   * {@code true} when the price is already more than a third of the way from the trigger to TP1
   * (ADR-0061): the move happened without us, typically after a gap or a restart, and entering now
   * would be chasing with a worse reward. A buy below its trigger or a sell above it is a better
   * price, never a chase.
   *
   * @param price the live price
   * @return whether to drop it instead of entering
   */
  public boolean chasedBy(double price) {
    int sign = idea.direction().sign();
    double toTarget = (idea.target1() - idea.trigger()) * sign;
    double past = (price - idea.trigger()) * sign;
    return toTarget > 0 && past > toTarget * CHASE_SHARE;
  }

  /**
   * {@code true} when the price reached the stop before the trigger (the idea was wrong).
   *
   * <p>Only when the price was on the safe side of the stop at arming (ADR-0053). A breakout often
   * has its stop between the price now and the trigger: a sell below 3654 with its stop at 3664,
   * armed at 3673. The price is already "past" that stop, which says nothing about the idea, and on
   * 10-11 Dec 2026 this dropped 19 such breakouts within a second of arming. Those wait for the
   * trigger, a newer read or the end of their time.
   *
   * @param price the live price
   * @return whether to drop it
   */
  public boolean stoppedBy(double price) {
    int sign = idea.direction().sign();
    boolean armedOnSafeSide = (priceAtArming - idea.stop()) * sign > 0;
    return armedOnSafeSide && (idea.stop() - price) * sign >= 0;
  }
}
