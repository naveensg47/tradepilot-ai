package ai.tradepilot.signal.scorecard;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One call: what was predicted and what happened.
 *
 * @param decisionId the decision, for the detail view
 * @param symbol instrument
 * @param madeAt when the call was made
 * @param direction LONG or SHORT
 * @param setupType the pattern behind it
 * @param conviction AI conviction 1-5
 * @param entry planned entry
 * @param stop planned stop
 * @param target1 TP1, the minimum points the call expects
 * @param target2 TP2
 * @param target3 TP3
 * @param targetPoints TP1's distance from the entry in points
 * @param riskPoints the stop's distance from the entry in points
 * @param result how it ended
 * @param bestTarget highest target reached (0 to 3)
 * @param points points won (positive) or lost (negative), partial exits included; {@code null}
 *     until it ends
 * @param bestMovePoints furthest move in the call's favour after the entry, in points; {@code null}
 *     before the entry
 * @param closedAt when it ended, or {@code null}
 */
public record Prediction(
    long decisionId,
    String symbol,
    Instant madeAt,
    String direction,
    String setupType,
    int conviction,
    BigDecimal entry,
    BigDecimal stop,
    BigDecimal target1,
    BigDecimal target2,
    BigDecimal target3,
    BigDecimal targetPoints,
    BigDecimal riskPoints,
    CallResult result,
    int bestTarget,
    BigDecimal points,
    BigDecimal bestMovePoints,
    Instant closedAt) {}
