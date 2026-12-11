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
   * {@code true} when the price reached the stop before the trigger (the idea was wrong).
   *
   * @param price the live price
   * @return whether to drop it
   */
  public boolean stoppedBy(double price) {
    return (idea.stop() - price) * idea.direction().sign() >= 0;
  }
}
