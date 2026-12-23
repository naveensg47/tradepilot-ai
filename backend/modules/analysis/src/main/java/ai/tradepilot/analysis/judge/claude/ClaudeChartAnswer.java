package ai.tradepilot.analysis.judge.claude;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * The JSON shape of an answer to the trader's question (ADR-0125); the API constrains Claude's
 * answer to the schema the SDK derives from this record.
 *
 * @param answer the answer
 * @param changesMind what would change it
 */
record ClaudeChartAnswer(
    @JsonPropertyDescription(
            "The answer in 1 to 5 short plain sentences (at most 90 words), the direct answer"
                + " first, then the reason with its prices. Plain text, no markdown.")
        String answer,
    @JsonPropertyDescription(
            "One plain sentence (at most 25 words) with the price or event that would change this"
                + " view. An empty string when the question is not about what price may do.")
        String changesMind) {}
