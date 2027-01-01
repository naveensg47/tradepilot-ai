package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A finished hidden day on which the user traded against the strategies and the AI (ADR-0203).
 *
 * @param userId who played
 * @param market key of the market
 * @param day the day
 * @param currency currency of the results
 * @param orders what the user ordered
 * @param own the user's result
 * @param rules the strategies' result
 * @param ai the AI's result, or {@code null} while it has not traded the day
 * @param finishedAt when the game ended
 */
public record PastDayGame(
    UUID userId,
    String market,
    LocalDate day,
    String currency,
    List<PlayerOrder> orders,
    Score own,
    Score rules,
    Score ai,
    Instant finishedAt) {

  /**
   * One trader's result.
   *
   * @param money result after costs, trades still running at their newest price
   * @param trades number of trades
   * @param won how many made money
   */
  public record Score(BigDecimal money, int trades, int won) {

    /** Adds up a result. */
    static Score of(DayResult result) {
      return new Score(
          result.trades().stream().map(DayTrade::money).reduce(BigDecimal.ZERO, BigDecimal::add),
          result.trades().size(),
          (int) result.trades().stream().filter(t -> t.money().signum() > 0).count());
    }
  }
}
