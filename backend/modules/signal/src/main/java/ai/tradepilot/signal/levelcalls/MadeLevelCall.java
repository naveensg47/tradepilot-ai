package ai.tradepilot.signal.levelcalls;

import ai.tradepilot.analysis.levels.LevelCall;
import java.time.Instant;

/**
 * A level call with the read that made it.
 *
 * @param decisionId the read
 * @param symbol instrument
 * @param madeAt when the read was made
 * @param call the call
 */
public record MadeLevelCall(long decisionId, String symbol, Instant madeAt, LevelCall call) {}
