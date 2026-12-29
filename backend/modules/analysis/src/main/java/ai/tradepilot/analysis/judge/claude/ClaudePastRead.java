package ai.tradepilot.analysis.judge.claude;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * The JSON shape of an answer about a past moment (ADR-0137): the live read's answer plus one
 * forecast, so every answer can be scored even when it plans no trade.
 *
 * @param read the same answer a live read gives
 * @param chanceHigherPct chance that the price is higher after the forecast hours
 */
record ClaudePastRead(
    @JsonPropertyDescription("Your full answer to the read, exactly as your instructions ask")
        ClaudeVerdict read,
    @JsonPropertyDescription(
            "Your honest chance in percent, 0 to 100, that the price 4 hours after this close is"
                + " higher than this close. 50 means you cannot tell.")
        int chanceHigherPct) {}
