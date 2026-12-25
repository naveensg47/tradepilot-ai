package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.tradereview.TradeCause;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * The JSON shape of a trade review (ADR-0135); the API constrains Claude's answer to the schema the
 * SDK derives from this record. The cause comes after the two findings, so it follows from them.
 *
 * @param wentRight what went right
 * @param wentWrong what went wrong
 * @param cause the main cause
 * @param lesson the lesson
 */
record ClaudeTradeReview(
    @JsonPropertyDescription(
            "What went right, one plain sentence for an everyday trader (at most 30 words) with the"
                + " price or points that show it. If nothing did, say so.")
        String wentRight,
    @JsonPropertyDescription(
            "What went wrong, one plain sentence (at most 30 words) with the price or points that"
                + " show it. If nothing did, say so. No jargon, abbreviations or R multiples.")
        String wentWrong,
    @JsonPropertyDescription(
            "The main cause. NORMAL_LOSS when the plan was sound and it simply did not work.")
        TradeCause cause,
    @JsonPropertyDescription(
            "One lesson for your own next trades (at most 30 words): what to look for or do"
                + " differently in the same situation, naming the situation. After a sound trade,"
                + " what to keep doing.")
        String lesson) {}
