package ai.tradepilot.analysis.judge.claude;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * The JSON shape of a second look (ADR-0134); the API constrains Claude's answer to the schema the
 * SDK derives from this record. The finding comes before the verdict, so the verdict follows from
 * it.
 *
 * @param finding what changed
 * @param reasonGone whether the plan's reason is gone
 */
record ClaudeSecondLook(
    @JsonPropertyDescription(
            "One short plain sentence for a trader (at most 25 words): what happened since the plan"
                + " that removes its reason, with the price; or why the reason still stands.")
        String finding,
    @JsonPropertyDescription(
            "true only when something that happened since the plan removes its reason, so the trade"
                + " should be skipped. false to enter as planned, also when unsure.")
        Boolean reasonGone) {}
