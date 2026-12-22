package ai.tradepilot.signal.levelcalls;

import java.time.Instant;

/**
 * A level call and how it turned out.
 *
 * @param made the call
 * @param result the result so far
 * @param settledAt when it was decided or gave up, {@code null} while open
 */
public record ScoredLevelCall(MadeLevelCall made, LevelCallResult result, Instant settledAt) {}
