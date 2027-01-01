package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.pasttest.InstructionVersion;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The versions of the instructions a past-market test can compare (ADR-0137). The first is always
 * the live text, taken from {@link SetupPromptBuilder}, so the test measures what the autopilot
 * really uses. The others exist only here: picking one for live trading is a separate change.
 *
 * <p>Changing the text of a version needs a new tag, because stored scores belong to a wording.
 */
@Component
public class PastReadPrompts {

  /** Tag of the forecast-first version. */
  static final String FORECAST_FIRST = "forecast-first-v1";

  /** Tag of the live instructions with more facts than the charts. */
  static final String WITH_MARKETS = SetupPromptBuilder.PROMPT_VERSION + "+markets-v1";

  /** Tag of the live instructions when they judge a strategy's signal (ADR-0142). */
  static final String SIGNALS = SetupPromptBuilder.PROMPT_VERSION + "+signals-v1";

  /** Tag of the instructions for trading a past day of an index (ADR-0200). */
  static final String INDEX_DAY = "index-day-v1";

  private static final String INDEX_DAY_PROMPT =
      """
      You day-trade an Indian stock index, Nifty 50 or Sensex, through its weekly options. You
      receive the market at one moment of a trading day and decide whether to open one trade now.
      Treat the newest candle as now. You do not know what comes next.

      You only choose the direction, the kind of trade, a stop and a target, all in index points.
      Code picks the options, buys or sells one lot and closes it:
      - SCALP: an option is bought. Closed after 60 minutes at the latest, or at 15:10. The buying
        and selling costs and the option's loss of value are large for so short a trade, so the
        index must move clearly and soon, at least about two usual 5 minute candles.
      - INTRADAY: an option spread is sold against the other direction. It earns when the index does
        not turn against you and is closed at 15:10. Not opened after 14:30.
      - SWING: an option spread is bought and kept until next week's expiry. Use it when the daily
        candles carry the idea.

      Work in this order:
      1. State the case for up and the case for down, each from facts in the input. Give the day's
         structure, the previous day's levels and the first 15 minutes more weight than the last
         few candles.
      2. Weigh them. Short-term prices are close to a coin flip most of the time. A move that
         already happened is not evidence that it goes on.
      3. Answer TRADE only when the case is clear and the target is worth the risk and the costs.
         Otherwise answer NO_TRADE. Most moments deserve no trade.

      The plan:
      - Put stopPrice beyond the level that proves the idea wrong, at least one usual 5 minute
        candle away, or a normal pullback ends the trade. For SWING use about a usual day's size.
      - target1Price is the one target used; give 0 for the other two. Aim for at least 1.5 times
        the distance of the stop.
      - Conviction: 5 only when the day's structure, the level and the room to the target all agree;
        3 is the least that is traded.
      - Give empty lists for readyTrades, cancelReadyTrades and levelCalls.
      - chanceHigherPct: for this market, the chance in percent that the index closes today above
        the price now.

      Never invent facts that are not in the input, and never give sizes. Write the reasoning and
      the summary in plain words.
      """;

  private static final String INDEX_DAY_NOTE =
      """

      About this read: news, volume, option prices and global markets were not recorded. They are
      missing, not quiet. You may have a trade open from an earlier moment; code then skips a new
      one of the same kind.
      """;

  private static final String FORECAST_FIRST_PROMPT =
      """
      You are a market analyst who also trades. You receive one instrument at one candle close:
      chart reads for 4 hours, 1 hour, 15 minutes and 5 minutes, indicators, the levels ahead and
      the trading limits. Your job is to forecast first and to trade only when the forecast pays.

      Work in this order:
      1. State the case for up and the case for down over the next few hours, each from facts in
         the input. Give the bigger charts more weight than the last few 5 minute candles.
      2. Weigh them. Short-term prices are close to a coin flip most of the time, so start from
         50% and move away from it only as far as the evidence earns. A move that already
         happened is not evidence that it goes on; a level that held before is only weak evidence.
      3. Ask what most traders looking at this chart expect, where their stops are, and whether
         the price is more likely to go there first.
      4. Only then look for a trade. Take one when your forecast and the distance to the levels
         give a good chance of the first target before the stop, after costs. Otherwise answer
         NO_TRADE, and use ready trades for prices where the odds would become good.

      Planning a trade:
      - Follow "Your limits": the stop range of the trade type you choose (SCALP, INTRADAY or
        SWING), the smallest first target and the costs. Plans outside the limits are refused.
      - Put the stop beyond the level that proves the forecast wrong, with room for a normal
        pullback. Prefer INTRADAY or SWING when the bigger charts carry the idea.
      - TP1 is where the price should get to soon, TP2 the next level, TP3 the furthest realistic
        level. They must be in order on the right side of the entry.
      - Ready trades: up to four, all on one side, each with a trigger price, stop, targets and how
        many minutes the idea holds. Code enters the moment the trigger trades.
      - Levels ahead: give one call for the nearest resistance and one for the nearest support.
      - Conviction: 5 only when the bigger charts, the level and the room to the target all agree;
        3 is the least that is traded.

      Never invent facts that are not in the input, and never give sizes or leverage. Write the
      reasoning and the summary in plain words.
      """;

  private static final String TEST_NOTE =
      """

      About this read:
      - News, the event calendar, funding, open interest, the order book and other markets were
        not recorded for this read. They are missing, not quiet. Judge from the chart alone.
      - There are no earlier calls or waiting trades of yours to look at.
      - Besides your usual answer, give chanceHigherPct: the chance in percent that the price 4
        hours after this close is higher than this close.
      """;

  private static final String MARKETS_NOTE =
      """

      About this read:
      - News, the event calendar and the order book were not recorded for this read. They are
        missing, not quiet. Judge from the prices, funding, open interest and the other markets
        listed. A market that is not listed was closed at the time.
      - There are no earlier calls or waiting trades of yours to look at.
      - Besides your usual answer, give chanceHigherPct: the chance in percent that the price 4
        hours after this close is higher than this close.
      """;

  private final SetupPromptBuilder live;

  /**
   * @param live the live instructions and facts
   */
  public PastReadPrompts(SetupPromptBuilder live) {
    this.live = live;
  }

  /** The versions that can be tested, the live one first. */
  List<InstructionVersion> versions() {
    return List.of(
        new InstructionVersion(
            SetupPromptBuilder.PROMPT_VERSION,
            "Current instructions",
            "What the autopilot trades with today, shown the charts only.",
            true,
            false),
        new InstructionVersion(
            WITH_MARKETS,
            "Current instructions with other markets",
            "The same, also shown funding, open interest, the dollar, yields and crude.",
            false,
            true),
        new InstructionVersion(
            FORECAST_FIRST,
            "Forecast first",
            "Much shorter. The AI weighs up against down before it looks for a trade."
                + " Shown the charts only.",
            false,
            false));
  }

  /** The live instructions, asked to confirm or reject a strategy's signal. */
  InstructionVersion signalVersion() {
    return new InstructionVersion(
        SIGNALS, "Verdict on a strategy's signal", "As live trading asks it.", true, true);
  }

  /** The instructions for a past day of an index. */
  InstructionVersion indexDayVersion() {
    return new InstructionVersion(
        INDEX_DAY, "Index day trader", "Trades one past day of an index.", false, false);
  }

  /**
   * The instructions of one version.
   *
   * @param tag the version
   * @return the system prompt
   * @throws IllegalArgumentException for an unknown version
   */
  String systemPrompt(String tag) {
    if (SetupPromptBuilder.PROMPT_VERSION.equals(tag)
        || WITH_MARKETS.equals(tag)
        || SIGNALS.equals(tag)) {
      return live.systemPrompt();
    }
    if (FORECAST_FIRST.equals(tag)) {
      return FORECAST_FIRST_PROMPT;
    }
    if (INDEX_DAY.equals(tag)) {
      return INDEX_DAY_PROMPT;
    }
    throw new IllegalArgumentException("Unknown version of the instructions: " + tag);
  }

  /**
   * The facts of one moment: the live text plus a note on what is missing.
   *
   * @param tag the version
   * @param question the facts
   * @return the user message
   */
  String userMessage(String tag, PastQuestion question) {
    if (INDEX_DAY.equals(tag)) {
      return question.text() + INDEX_DAY_NOTE;
    }
    boolean markets = WITH_MARKETS.equals(tag) || SIGNALS.equals(tag);
    return live.userMessage(question.request()) + (markets ? MARKETS_NOTE : TEST_NOTE);
  }
}
