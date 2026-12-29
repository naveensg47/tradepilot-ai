package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * The JSON shape of an opinion on a rule's trade (ADR-0175); the API constrains Claude's answer to
 * the schema the SDK derives from this record. The verdict comes after both sides, so it follows
 * from them.
 *
 * @param inFavour what speaks for the trade
 * @param against what speaks against it
 * @param verdict the verdict
 * @param watch what to watch
 */
record ClaudeTradeOpinion(
    @JsonPropertyDescription(
            "The strongest point for this trade, one plain sentence for an everyday trader (at most"
                + " 30 words) with the price that shows it. If there is none, say so.")
        String inFavour,
    @JsonPropertyDescription(
            "The strongest point against this trade, one plain sentence (at most 30 words) with the"
                + " price that shows it. If there is none, say so. No jargon or abbreviations.")
        String against,
    @JsonPropertyDescription(
            "AGREES when the market supports the trade, DISAGREES when it speaks against it, UNSURE"
                + " when neither side is clearly stronger.")
        TradeVerdict verdict,
    @JsonPropertyDescription(
            "The one price or event that will show whether the trade works, one plain sentence (at"
                + " most 25 words).")
        String watch) {}
