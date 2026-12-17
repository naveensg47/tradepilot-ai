package ai.tradepilot.analysis.judge.claude;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * The JSON shape of the morning game plan's answer (ADR-0080); the API constrains Claude's answer
 * to the schema the SDK derives from this record.
 *
 * @param markets one plan per market asked about, in the same order
 * @param watch what matters most today
 */
record ClaudeGamePlan(
    @JsonPropertyDescription("One plan per market in the facts, in the same order.")
        List<Market> markets,
    @JsonPropertyDescription(
            "1 or 2 plain sentences (at most 40 words) for an everyday trader: the one or two"
                + " things that matter most today, such as a news time or a market open.")
        String watch) {

  /**
   * One market.
   *
   * @param symbol the instrument symbol exactly as given
   * @param lean which way to lean today
   * @param why why, in plain words
   * @param levels the key prices
   * @param ifUp the plan if price goes up
   * @param ifDown the plan if price goes down
   */
  record Market(
      @JsonPropertyDescription("The instrument symbol exactly as given, e.g. XAUTUSD.")
          String symbol,
      @JsonPropertyDescription(
              "UP to look for buys today, DOWN to look for sells, WAIT when the charts disagree"
                  + " or big news decides the day.")
          Lean lean,
      @JsonPropertyDescription(
              "One plain sentence (at most 25 words), no indicator names or jargon: why this"
                  + " lean.")
          String why,
      @JsonPropertyDescription(
              "2 to 5 key prices from the facts (levels given there), nearest to the price first.")
          List<KeyLevel> levels,
      @JsonPropertyDescription(
              "One plain sentence (at most 25 words): what you will look for if price rises into"
                  + " the levels above, with the price.")
          String ifUp,
      @JsonPropertyDescription(
              "One plain sentence (at most 25 words): what you will look for if price falls into"
                  + " the levels below, with the price.")
          String ifDown) {}

  /**
   * One key price.
   *
   * @param price the price
   * @param label what it is
   */
  record KeyLevel(
      @JsonPropertyDescription("The price.") double price,
      @JsonPropertyDescription("What it is in 2 to 5 plain words, e.g. \"yesterday's high\".")
          String label) {}

  /** Which way to lean. */
  enum Lean {
    UP,
    DOWN,
    WAIT
  }
}
