package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.pasttest.PastQuestion;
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
   * @param market key of the market
   * @param day the day
   * @return its prices
   */
  DayChart chart(String market, LocalDate day);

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
   * Trades the user's own orders (ADR-0202).
   *
   * @param market key of the market
   * @param day the day
   * @param orders the orders
   * @return what became of them
   */
  DayResult orders(String market, LocalDate day, List<PlayerOrder> orders);
}
