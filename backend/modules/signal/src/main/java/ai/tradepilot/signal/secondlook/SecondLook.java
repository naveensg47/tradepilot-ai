package ai.tradepilot.signal.secondlook;

import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One second look at a waiting trade (ADR-0134).
 *
 * <p><b>Table {@code second_look}</b> (Flyway V72). Why it exists: a skipped trade leaves no result
 * of its own, so nobody could tell whether skipping helped. Each look keeps the plan's prices and
 * is followed to the first target or the stop, and its AI cost counts in the daily cap.
 *
 * @param id database id, {@code null} before it is stored
 * @param readyTradeId the waiting trade
 * @param symbol instrument
 * @param direction buy or sell
 * @param lookedAt when the price reached the entry
 * @param entry the entry price
 * @param stop the stop
 * @param target1 the first target
 * @param verdict enter, skip or no answer
 * @param reason the AI's sentence, or why there was no answer
 * @param waitedMillis how long the entry waited
 * @param priceAfter the live price after the wait, {@code null} when unknown
 * @param promptVersion version of the prompt
 * @param aiModel model that answered, {@code null} when no call was made
 * @param inputTokens prompt tokens billed
 * @param outputTokens answer tokens billed
 * @param costDollars what the call cost
 * @param outcome what the market did next, {@code null} while it is followed
 * @param points price points per unit won (positive) or lost, before costs; {@code null} while open
 * @param settledAt when that was decided
 */
public record SecondLook(
    Long id,
    long readyTradeId,
    String symbol,
    Direction direction,
    Instant lookedAt,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1,
    SecondLookVerdict verdict,
    String reason,
    long waitedMillis,
    BigDecimal priceAfter,
    String promptVersion,
    String aiModel,
    long inputTokens,
    long outputTokens,
    BigDecimal costDollars,
    SecondLookOutcome outcome,
    BigDecimal points,
    Instant settledAt) {}
