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
 * @param stopPrice the AI's own stop-loss price for a trade it plans itself (prompt v6), else 0
 * @param target1Price first target: the minimum move the AI expects to capture, else 0
 * @param target2Price second target, else 0
 * @param target3Price final target, else 0
 * @param tradeType what kind of trade the AI's own plan is: scalp, intraday or swing (prompt v13,
 *     ADR-0114); it decides the stop range and how the trade is held
 * @param readyTrades up to four trades that may set up soon, entered by code when the price reaches
 *     the trigger (prompt v7, ADR-0039; four since the trade map, v9, ADR-0061)
 * @param cancelReadyTrades numbers of earlier waiting ready trades to cancel (prompt v9)
 * @param levelCalls what price is expected to do at the nearest resistance and support (prompt v16,
 *     ADR-0122)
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
    @JsonPropertyDescription(
            "Plain-English reasoning in at most 4 sentences: the levels, candles and news behind it")
        String reasoning,
    @JsonPropertyDescription("2 to 5 short facts from the input that mattered most")
        List<String> keyFactors,
    @JsonPropertyDescription(
            "One sentence of at most 25 words for an everyday trader with no technical"
                + " background: what you are doing and the main reason, in plain words. No"
                + " indicator names, abbreviations, R multiples, regime labels or prices.")
        String summary,
    @JsonPropertyDescription(
            "For TRADE: your stop-loss price, just beyond the level or candle that proves the idea"
                + " wrong. 0 for NO_TRADE.")
        double stopPrice,
    @JsonPropertyDescription(
            "For TRADE: TP1, the first level price should reach soon; the minimum points you expect"
                + " to capture. 0 for NO_TRADE.")
        double target1Price,
    @JsonPropertyDescription("For TRADE: TP2, the next level beyond TP1. 0 for NO_TRADE.")
        double target2Price,
    @JsonPropertyDescription(
            "For TRADE: TP3, the furthest realistic level for this move. 0 for NO_TRADE.")
        double target3Price,
    @JsonPropertyDescription(
            "For TRADE: SCALP (5 minute chart, held minutes to about 2 hours), INTRADAY (15 minute"
                + " chart, held a few hours) or SWING (1 hour chart, held up to a day or two). Pick"
                + " the one whose chart the stop and targets come from; it sets the allowed stop"
                + " range. SCALP for NO_TRADE.")
        TradeType tradeType,
    @JsonPropertyDescription(
            "Your trade map: up to 4 new trades that may set up within the next two hours, entered"
                + " automatically the moment the price reaches the trigger (empty list when none)."
                + " Give them whether or not you trade now.")
        List<Ready> readyTrades,
    @JsonPropertyDescription(
            "Numbers (#) of earlier waiting trades from your map to cancel because the market"
                + " proved them wrong; empty to keep them all")
        List<Long> cancelReadyTrades,
    @JsonPropertyDescription(
            "Your call on the nearest resistance above and the nearest support below: at most one"
                + " each. Give them on every answer, trade or not, when the levels are listed.")
        List<Level> levelCalls) {

  /**
   * A call on one level.
   *
   * @param levelPrice the level
   * @param expect what price does there
   * @param targetPrice where price goes next
   * @param reason why, in one plain sentence
   */
  record Level(
      @JsonPropertyDescription("The support or resistance price") double levelPrice,
      @JsonPropertyDescription(
              "TURN_BACK: price turns at the level. BREAK: price goes through and carries on."
                  + " FAKE_BREAK: price pokes through, takes the stops and comes back.")
          Expect expect,
      @JsonPropertyDescription(
              "The price it should reach next: beyond the level for BREAK, back on the side it"
                  + " came from for TURN_BACK and FAKE_BREAK")
          double targetPrice,
      @JsonPropertyDescription(
              "Why, in one plain sentence of at most 30 words a beginner understands: name the"
                  + " facts (volume, trend, earlier tests, who is pushing, news)")
          String reason) {}

  /** What price does at a level, mirroring {@link ai.tradepilot.analysis.levels.LevelBehaviour}. */
  enum Expect {
    TURN_BACK,
    BREAK,
    FAKE_BREAK
  }

  /**
   * A trade that may set up soon.
   *
   * @param direction LONG or SHORT
   * @param setupType kind of setup
   * @param conviction 1 to 5 if the trigger trades
   * @param triggerPrice enter when the price reaches this
   * @param stopPrice stop-loss
   * @param target1Price TP1
   * @param target2Price TP2, or 0
   * @param target3Price TP3, or 0
   * @param validMinutes how long the idea holds
   * @param reason why, in one plain sentence
   * @param tradeType scalp, intraday or swing (prompt v13, ADR-0114)
   */
  record Ready(
      @JsonPropertyDescription("LONG or SHORT") Side direction,
      @JsonPropertyDescription("Kind of setup") Kind setupType,
      @JsonPropertyDescription("Conviction 1 to 5 if the trigger trades") int conviction,
      @JsonPropertyDescription(
              "Enter the moment the price reaches this: at the level for a retest or a turn back,"
                  + " beyond it for a breakout you expect to hold")
          double triggerPrice,
      @JsonPropertyDescription("Stop-loss price, beyond the level that proves the idea wrong")
          double stopPrice,
      @JsonPropertyDescription("TP1 price") double target1Price,
      @JsonPropertyDescription("TP2 price, or 0") double target2Price,
      @JsonPropertyDescription("TP3 price, or 0") double target3Price,
      @JsonPropertyDescription(
              "Minutes the idea stays valid: 15 to 120 for a scalp, up to 240 for an intraday"
                  + " trade, up to 480 for a swing")
          int validMinutes,
      @JsonPropertyDescription("Why, in one plain sentence") String reason,
      @JsonPropertyDescription("SCALP, INTRADAY or SWING, as for your own plan")
          TradeType tradeType) {}

  /** The kind of trade, mirroring {@link ai.tradepilot.common.domain.TradingStyle}. */
  enum TradeType {
    SCALP,
    INTRADAY,
    SWING
  }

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
    OPENING_BREAKOUT,
    OPENING_FAKEOUT,
    NEWS_FOLLOW_THROUGH,
    NEWS_REVERSAL,
    NONE
  }
}
