package ai.tradepilot.backtest.pastday;

import ai.tradepilot.backtest.pastday.PastDayGame.Score;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * "You against the AI" (ADR-0202): the user trades a past day without being told which one, on the
 * same prices, costs and sizes as the strategies and the AI. No order leaves the app and nothing
 * here costs AI money; the AI joins only when the user starts it ({@link PastDayAi}).
 */
@Service
public class PastDayGames {

  private static final Logger log = LoggerFactory.getLogger(PastDayGames.class);

  /** More orders than anyone places by hand in a day; keeps one request small. */
  private static final int MOST_ORDERS = 60;

  /** Days tried before giving up, so a feed that is down is not asked twenty times. */
  private static final int MOST_TRIES = 3;

  private final PastDayService days;
  private final PastDayRepository runs;
  private final PastDayGameRepository games;
  private final Clock clock;
  private final Random random = new Random();

  /**
   * @param days plays the days
   * @param runs the AI's answers
   * @param games finished games
   * @param clock time source
   */
  public PastDayGames(
      PastDayService days, PastDayRepository runs, PastDayGameRepository games, Clock clock) {
    this.days = days;
    this.runs = runs;
    this.games = games;
    this.clock = clock;
  }

  /**
   * Picks a day the user has not played yet.
   *
   * @param userId the user
   * @param market key of the market
   * @return the day; the screen keeps it hidden until the game is over
   * @throws IllegalArgumentException for an unknown market
   * @throws IllegalStateException when every day has been played
   */
  public LocalDate hidden(UUID userId, String market) {
    DayMarket found =
        days.markets().stream()
            .filter(m -> m.key().equals(market))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown market: " + market));
    Set<LocalDate> played = games.played(userId, market);
    List<LocalDate> left = found.days().stream().filter(d -> !played.contains(d)).toList();
    if (left.isEmpty()) {
      throw new IllegalStateException(
          "You have played every day there are prices for. A new one comes with each trading day.");
    }
    List<LocalDate> shuffled = new ArrayList<>(left);
    Collections.shuffle(shuffled, random);
    for (LocalDate day : shuffled.subList(0, Math.min(MOST_TRIES, shuffled.size()))) {
      try {
        days.replayer(market, day).chart(market, day);
        return day;
      } catch (IllegalStateException e) {
        // A game must not start on a day that cannot be played, and must not name it either.
        log.warn("{} {} cannot be played: {}", market, day, e.getMessage());
      }
    }
    throw new IllegalStateException("The price feed does not answer. Try again in a few minutes.");
  }

  /**
   * What becomes of the user's orders.
   *
   * @param market key of the market
   * @param day the day
   * @param orders all orders placed so far
   * @return their trades; the screen shows each only once its time has come
   * @throws IllegalArgumentException for an unknown day or too many orders
   */
  public DayResult play(String market, LocalDate day, List<PlayerOrder> orders) {
    if (orders.size() > MOST_ORDERS) {
      throw new IllegalArgumentException("At most " + MOST_ORDERS + " orders a day.");
    }
    return days.replayer(market, day).orders(market, day, orders);
  }

  /**
   * Ends a game and stores who did how well. Only the first result of a day counts.
   *
   * @param userId the user
   * @param market key of the market
   * @param day the day
   * @param orders all orders of the day
   * @return every finished game, newest first
   */
  public List<PastDayGame> finish(
      UUID userId, String market, LocalDate day, List<PlayerOrder> orders) {
    DayResult own = play(market, day, orders);
    PastDayView view = days.view(userId, market, day);
    PastDayGame game =
        new PastDayGame(
            userId,
            market,
            day,
            view.chart().currency(),
            List.copyOf(orders),
            Score.of(own),
            Score.of(view.rules()),
            ai(userId, market, day).orElse(null),
            clock.instant());
    if (games.add(game)) {
      log.info("Game on {} {} finished: {} trade(s)", market, day, game.own().trades());
    }
    return games(userId);
  }

  /**
   * Every finished game. The AI's result is added when it traded the day after the game ended.
   *
   * @param userId the user
   * @return the games, newest first
   */
  public List<PastDayGame> games(UUID userId) {
    List<PastDayGame> out = new ArrayList<>();
    for (PastDayGame game : games.games(userId)) {
      Optional<Score> late =
          game.ai() == null ? ai(userId, game.market(), game.day()) : Optional.empty();
      late.ifPresent(score -> games.settle(game, score));
      out.add(late.map(score -> withAi(game, score)).orElse(game));
    }
    return out;
  }

  /** The AI's result on a day, or empty while it has none. */
  private Optional<Score> ai(UUID userId, String market, LocalDate day) {
    try {
      return runs.newest(userId, market, day)
          .filter(run -> run.status() == PastDayRun.Status.DONE)
          .map(run -> Score.of(days.replayer(market, day).answers(market, day, run.answers())));
    } catch (IllegalArgumentException | IllegalStateException e) {
      // Too long ago for the feed: the game stays without the AI.
      log.debug("No result of the AI on {} {}: {}", market, day, e.getMessage());
      return Optional.empty();
    }
  }

  private static PastDayGame withAi(PastDayGame g, Score ai) {
    return new PastDayGame(
        g.userId(),
        g.market(),
        g.day(),
        g.currency(),
        g.orders(),
        g.own(),
        g.rules(),
        ai,
        g.finishedAt());
  }
}
