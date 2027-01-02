package ai.tradepilot.backtest.pastday;

import java.time.LocalDate;
import java.util.UUID;

/**
 * One day's practice: a hidden past day, the same until the next morning (ADR-0205).
 *
 * @param userId who practises
 * @param account the broker account it belongs to
 * @param on the day it was started on, in India
 * @param market key of the market
 * @param day the past day that is traded
 * @param result the finished game, or {@code null} while there is none
 */
public record PracticeRound(
    UUID userId, String account, LocalDate on, String market, LocalDate day, Result result) {

  /**
   * What counts of the finished game.
   *
   * @param currency currency of the results
   * @param own the user's result
   * @param rules the strategies' result
   */
  public record Result(String currency, PastDayGame.Score own, PastDayGame.Score rules) {

    /**
     * One star for finishing, one for a day that made money and one for beating the strategies. The
     * last two need a trade, or ending the day at once would earn them.
     *
     * @return 1 to 3
     */
    public int stars() {
      int stars = 1;
      if (own.trades() > 0) {
        stars += own.money().signum() > 0 ? 1 : 0;
        stars += own.money().compareTo(rules.money()) > 0 ? 1 : 0;
      }
      return stars;
    }
  }

  /** Whether the day was played to its end. */
  public boolean done() {
    return result != null;
  }
}
