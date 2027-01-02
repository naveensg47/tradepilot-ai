package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.common.domain.HardDay;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Plays past days of one kind of market (ADR-0200). Strategy pattern: Delta's futures and the
 * weekly options on Indian indexes trade very differently, the screen and the AI's cost do not.
 */
interface DayReplayer {

  /**
   * @return the markets with their days
   */
  List<DayMarket> markets();

  /**
   * The days that hurt most, for the worst-day test (ADR-0204). They can be replayed like the
   * listed days, however old they are.
   *
   * @param market key of the market
   * @return the hardest first
   * @throws IllegalArgumentException for an unknown market
   */
  List<HardDay> hardest(String market);

  /**
   * What the account puts at risk.
   *
   * @param userId whose account
   * @return its limits, or {@code null} when trades have a fixed size
   */
  HardDays.Stakes stakes(UUID userId);

  /**
   * @param market key of the market
   * @param day the day
   * @return its prices
   */
  DayChart chart(String market, LocalDate day);

  /**
   * The options that could be traded on the day (ADR-0213).
   *
   * @param market key of the market
   * @param day the day
   * @return calls and puts through the day
   * @throws IllegalArgumentException for a market without options
   */
  default DayChain chain(String market, LocalDate day) {
    throw new IllegalArgumentException("This market is traded without options.");
  }

  /**
   * Lets the strategies trade the day.
   *
   * @param userId whose strategies
   * @param market key of the market
   * @param day the day
   * @return what became of it
   */
  DayResult rules(UUID userId, String market, LocalDate day);

  /**
   * @return tag of the instructions the AI gets
   */
  String version();

  /**
   * @return minutes between two questions the user can choose from, longest first
   */
  List<Integer> steps();

  /**
   * Moments the AI would be asked about.
   *
   * @param market key of the market
   * @param day the day
   * @param every time between two questions
   * @return the moments, oldest first
   */
  List<Instant> moments(String market, LocalDate day, Duration every);

  /**
   * One question with only what was known at its moment.
   *
   * @param market key of the market
   * @param day the day
   * @param at the moment
   * @return the question; its key is the moment in epoch seconds
   */
  PastQuestion question(String market, LocalDate day, Instant at);

  /**
   * Trades the AI's answers.
   *
   * @param market key of the market
   * @param day the day
   * @param answers its answers
   * @return what became of them
   */
  DayResult answers(String market, LocalDate day, List<DayAnswer> answers);

  /**
   * Trades the user's own orders (ADR-0203).
   *
   * @param market key of the market
   * @param day the day
   * @param orders the orders
   * @return what became of them
   */
  DayResult orders(String market, LocalDate day, List<PlayerOrder> orders);
}
