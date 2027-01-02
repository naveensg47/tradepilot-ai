package ai.tradepilot.backtest.pastday;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Stored games on hidden past days (ADR-0203). */
public interface PastDayGameRepository {

  /**
   * Stores a finished game. The first result of a day counts; a second one is ignored.
   *
   * @param game the game
   * @return whether it was stored
   */
  boolean add(PastDayGame game);

  /**
   * Adds the AI's result once it has traded the day.
   *
   * @param game the game
   * @param ai the AI's result
   */
  void settle(PastDayGame game, PastDayGame.Score ai);

  /**
   * @param userId who played
   * @return all games, newest first
   */
  List<PastDayGame> games(UUID userId);

  /**
   * @param userId who played
   * @param market key of the market
   * @return days already played, and days a practice round has shown (ADR-0205)
   */
  Set<LocalDate> played(UUID userId, String market);
}
