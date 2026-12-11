package ai.tradepilot.analysis.judge.claude;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * The JSON shape Claude must answer in. The Anthropic SDK derives a JSON schema from this record
 * and the API constrains the answer to it (structured outputs); {@link ClaudeSetupJudge} then
 * checks the business rules the schema cannot express.
 *
 * @param decision whether to trade now
 * @param direction trade direction, NONE for no trade
 * @param setupType kind of setup, NONE for no trade
 * @param conviction 1 (weak) to 5 (very strong)
 * @param invalidation what would prove the idea wrong
 * @param reasoning short explanation for the user
 * @param keyFactors the few facts that mattered most
 * @param summary one jargon-free sentence for an everyday trader (prompt v2)
 */
record ClaudeVerdict(
    @JsonPropertyDescription(
            "TRADE only for a clear, high-quality setup right now; otherwise NO_TRADE")
        Decision decision,
    @JsonPropertyDescription("LONG or SHORT for TRADE; NONE for NO_TRADE") Side direction,
    @JsonPropertyDescription("Kind of setup; NONE for NO_TRADE") Kind setupType,
    @JsonPropertyDescription("Conviction from 1 (weak) to 5 (very strong); use 1 for NO_TRADE")
        int conviction,
    @JsonPropertyDescription(
            "The market behaviour that would prove this idea wrong, in one sentence. For NO_TRADE,"
                + " what would need to change for a setup to appear.")
        String invalidation,
    @JsonPropertyDescription("Plain-English reasoning in at most 4 sentences, no price targets")
        String reasoning,
    @JsonPropertyDescription("2 to 5 short facts from the input that mattered most")
        List<String> keyFactors,
    @JsonPropertyDescription(
            "One sentence of at most 25 words for an everyday trader with no technical"
                + " background: what you are doing and the main reason, in plain words. No"
                + " indicator names, abbreviations, R multiples, regime labels or prices.")
        String summary) {

  /** Trade or not. */
  enum Decision {
    TRADE,
    NO_TRADE
  }

  /** Direction, with NONE for no trade. */
  enum Side {
    LONG,
    SHORT,
    NONE
  }

  /** Setup kinds, mirroring {@link ai.tradepilot.analysis.judge.SetupType}. */
  enum Kind {
    TREND_PULLBACK,
    BREAKOUT,
    RANGE_REVERSAL,
    MOMENTUM_CONTINUATION,
    LIQUIDITY_SWEEP,
    BREAK_RETEST,
    NONE
  }
}
