package ai.tradepilot.signal.targetcheck;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Result of replaying one setup.
 *
 * @param outcome how it ended against the point target
 * @param resultPoints points won (positive) or lost (negative) before fees: the target, minus the
 *     stop distance, or the move at the end of the holding time; zero when not filled
 * @param timeToTarget how long the target took; {@code null} unless the target was reached
 * @param t1First whether the code's first target (1R) was reached before the stop
 * @param stopPoints distance from entry to stop in points
 * @param t1Points distance from entry to the first target in points
 */
public record ReplayResult(
    TargetOutcome outcome,
    BigDecimal resultPoints,
    Duration timeToTarget,
    boolean t1First,
    BigDecimal stopPoints,
    BigDecimal t1Points) {}
