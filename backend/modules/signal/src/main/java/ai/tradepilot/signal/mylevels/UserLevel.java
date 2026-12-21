package ai.tradepilot.signal.mylevels;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Table {@code user_level}: why it exists. The trader often sees a price that matters before any
 * rule does (an old high, a level a news story named). Each row is one horizontal level the trader
 * drew on an instrument's chart; price reaching it sends an alert, and the AI's read lists it
 * (ADR-0111).
 *
 * @param id row id
 * @param userId the trader who drew it
 * @param symbol instrument, for example {@code XAUTUSD}
 * @param price the level
 * @param note the trader's label, or {@code null}
 * @param createdAt when it was drawn
 * @param updatedAt when it was last moved or relabelled
 * @param lastReachedAt when price last reached it, or {@code null} if it has not yet
 */
public record UserLevel(
    long id,
    UUID userId,
    String symbol,
    BigDecimal price,
    String note,
    Instant createdAt,
    Instant updatedAt,
    Instant lastReachedAt) {

  /**
   * A copy with a new last-reached time.
   *
   * @param at when price reached it
   * @return the copy
   */
  public UserLevel reachedAt(Instant at) {
    return new UserLevel(id, userId, symbol, price, note, createdAt, updatedAt, at);
  }
}
