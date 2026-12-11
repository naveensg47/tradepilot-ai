package ai.tradepilot.analysis.judge.claude;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * The JSON shape of the nightly review's answer (ADR-0042); the API constrains Claude's answer to
 * the schema the SDK derives from this record.
 *
 * @param summary how the day went, for the morning report
 * @param lessons concrete lessons for the next reads
 */
record ClaudeReview(
    @JsonPropertyDescription(
            "2 or 3 plain sentences for an everyday trader: how yesterday's calls went and why. No"
                + " jargon, abbreviations or R multiples.")
        String summary,
    @JsonPropertyDescription(
            "3 to 5 short lessons (each at most 30 words) for your own next market reads, drawn"
                + " only from the facts: what to keep doing, what to avoid, which conditions or"
                + " setups worked or failed. Concrete, e.g. 'Shorts into the 3,700 round number"
                + " stopped out three times; wait for a close below it.'")
        List<String> lessons) {}
