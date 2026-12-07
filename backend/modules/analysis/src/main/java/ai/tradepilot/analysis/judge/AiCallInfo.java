package ai.tradepilot.analysis.judge;

/**
 * Audit facts about one AI call: which model answered, what it cost in tokens and how long it took.
 * Stored with the decision so cost and latency can be reported.
 *
 * @param model model id that answered
 * @param inputTokens prompt tokens billed
 * @param outputTokens output tokens billed (thinking included)
 * @param latencyMillis wall-clock time of the call
 */
public record AiCallInfo(String model, long inputTokens, long outputTokens, long latencyMillis) {}
