package ai.tradepilot.api.pastday;

import ai.tradepilot.backtest.pastday.DayChain;
import ai.tradepilot.backtest.pastday.DayMarket;
import ai.tradepilot.backtest.pastday.DayResult;
import ai.tradepilot.backtest.pastday.HardDays;
import ai.tradepilot.backtest.pastday.PastDayAi;
import ai.tradepilot.backtest.pastday.PastDayAiView;
import ai.tradepilot.backtest.pastday.PastDayGame;
import ai.tradepilot.backtest.pastday.PastDayGames;
import ai.tradepilot.backtest.pastday.PastDayService;
import ai.tradepilot.backtest.pastday.PastDayView;
import ai.tradepilot.backtest.pastday.PlayerOrder;
import ai.tradepilot.backtest.pastday.PracticeRound;
import ai.tradepilot.backtest.pastday.PracticeRounds;
import ai.tradepilot.common.exchange.ExchangeException;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Trading a past day as if it were happening now (ADR-0200). The strategies replay for free; the AI
 * costs money, so its cost is shown first and only a POST starts it.
 */
@RestController
@RequestMapping("/api/v1/past-days")
public class PastDayController {

  private static final Logger log = LoggerFactory.getLogger(PastDayController.class);

  /** Practice rounds sent to the screen. */
  private static final int ROUNDS_SHOWN = 14;

  private final PastDayService days;
  private final PastDayAi ai;
  private final PastDayGames games;
  private final PracticeRounds practice;

  /**
   * @param days plays the days
   * @param ai lets the AI trade them
   * @param games the user's own games on hidden days
   * @param practice the daily practice
   */
  public PastDayController(
      PastDayService days, PastDayAi ai, PastDayGames games, PracticeRounds practice) {
    this.days = days;
    this.ai = ai;
    this.games = games;
    this.practice = practice;
  }

  /**
   * How often to ask the AI.
   *
   * @param everyMinutes one of the offered choices
   */
  public record StartRequest(int everyMinutes) {}

  /**
   * The markets with the days that can be picked.
   *
   * @return markets of every account
   */
  @GetMapping
  public List<DayMarket> markets() {
    return days.markets();
  }

  /**
   * The hardest days of a market, for the worst-day test (ADR-0204).
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @return the days and the account's limits
   */
  @GetMapping("/{market}/hardest")
  public HardDays hardest(Principal principal, @PathVariable String market) {
    return answer(() -> days.hardest(user(principal), market));
  }

  /**
   * A day with the trades of the strategies.
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @param day the day
   * @return prices and trades
   */
  @GetMapping("/{market}/{day}")
  public PastDayView day(
      Principal principal, @PathVariable String market, @PathVariable LocalDate day) {
    return answer(() -> days.view(user(principal), market, day));
  }

  /**
   * The calls and puts of a day (ADR-0213). The screen shows them only up to its clock's time.
   *
   * @param market key of the market
   * @param day the day
   * @return estimated prices through the day
   */
  @GetMapping("/{market}/{day}/options")
  public DayChain options(@PathVariable String market, @PathVariable LocalDate day) {
    return answer(() -> days.chain(market, day));
  }

  /**
   * The AI's part of a day.
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @param day the day
   * @return its cost, where it stands and what it did
   */
  @GetMapping("/{market}/{day}/ai")
  public PastDayAiView ai(
      Principal principal, @PathVariable String market, @PathVariable LocalDate day) {
    return answer(() -> ai.view(user(principal), market, day));
  }

  /**
   * Lets the AI trade the day. It costs money inside the daily AI cap.
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @param day the day
   * @param request how often to ask
   * @return the AI's part of the day
   */
  @PostMapping("/{market}/{day}/ai")
  public PastDayAiView start(
      Principal principal,
      @PathVariable String market,
      @PathVariable LocalDate day,
      @RequestBody StartRequest request) {
    return answer(() -> {
      ai.start(user(principal), market, day, request.everyMinutes());
      return ai.view(user(principal), market, day);
    });
  }

  /**
   * Stops the AI on this day.
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @param day the day
   * @return the AI's part of the day
   */
  @PostMapping("/{market}/{day}/ai/stop")
  public PastDayAiView stop(
      Principal principal, @PathVariable String market, @PathVariable LocalDate day) {
    return answer(() -> {
      ai.stop(user(principal), market, day);
      return ai.view(user(principal), market, day);
    });
  }

  /**
   * The user's orders of a game.
   *
   * @param orders all orders placed so far
   */
  public record OrdersRequest(List<PlayerOrder> orders) {

    /** No orders is a day without a trade. */
    public OrdersRequest {
      orders = orders == null ? List.of() : List.copyOf(orders);
    }
  }

  /**
   * A day for a game.
   *
   * @param day the day, which the screen hides until the end
   */
  public record HiddenDay(LocalDate day) {}

  /**
   * A finished game for the screen, without the user's id and orders.
   *
   * @param market key of the market
   * @param day the day
   * @param currency currency of the results
   * @param own the user's result
   * @param rules the strategies' result
   * @param ai the AI's result, or {@code null} while it has not traded the day
   */
  public record GameView(
      String market,
      LocalDate day,
      String currency,
      PastDayGame.Score own,
      PastDayGame.Score rules,
      PastDayGame.Score ai) {

    private static List<GameView> of(List<PastDayGame> games) {
      return games.stream()
          .map(g -> new GameView(g.market(), g.day(), g.currency(), g.own(), g.rules(), g.ai()))
          .toList();
    }
  }

  /**
   * The user's finished games (ADR-0203).
   *
   * @param principal the signed-in user
   * @return the games, newest first
   */
  @GetMapping("/games")
  public List<GameView> games(Principal principal) {
    return answer(() -> GameView.of(games.games(user(principal))));
  }

  /**
   * A practice round for the screen.
   *
   * @param on the day it was started on
   * @param market key of the market
   * @param day the past day, which the screen hides until the round is finished
   * @param stars 1 to 3, or {@code null} while it is not finished
   * @param money the user's result, or {@code null} while it is not finished
   * @param currency currency of the result
   */
  public record RoundView(
      LocalDate on,
      String market,
      LocalDate day,
      Integer stars,
      BigDecimal money,
      String currency) {

    private static RoundView of(PracticeRound r) {
      PracticeRound.Result result = r.result();
      return result == null
          ? new RoundView(r.on(), r.market(), r.day(), null, null, null)
          : new RoundView(
              r.on(), r.market(), r.day(), result.stars(), result.own().money(), result.currency());
    }
  }

  /**
   * Where the practice stands.
   *
   * @param today today in India
   * @param streak days in a row with a finished round
   * @param best the longest such row ever
   * @param rounds the newest rounds, newest first
   */
  public record PracticeView(LocalDate today, int streak, int best, List<RoundView> rounds) {}

  /**
   * The user's practice (ADR-0205). Fast enough for the home page: no prices are loaded.
   *
   * @param principal the signed-in user
   * @param account {@code DELTA} or {@code ZERODHA}
   * @return streak and newest rounds
   */
  @GetMapping("/practice")
  public PracticeView practice(Principal principal, @RequestParam String account) {
    PracticeRounds.Standing s = practice.standing(user(principal), account);
    return new PracticeView(
        s.on(),
        s.streak(),
        s.best(),
        s.rounds().stream().limit(ROUNDS_SHOWN).map(RoundView::of).toList());
  }

  /**
   * Starts today's round, or returns the one already started.
   *
   * @param principal the signed-in user
   * @param account {@code DELTA} or {@code ZERODHA}
   * @return the round
   */
  @PostMapping("/practice")
  public RoundView startPractice(Principal principal, @RequestParam String account) {
    return answer(() -> RoundView.of(practice.start(user(principal), account)));
  }

  /**
   * Picks a day the user has not played yet.
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @return the day
   */
  @GetMapping("/{market}/hidden")
  public HiddenDay hidden(Principal principal, @PathVariable String market) {
    return answer(() -> new HiddenDay(games.hidden(user(principal), market)));
  }

  /**
   * What becomes of the user's orders. Nothing is stored and no order leaves the app.
   *
   * @param market key of the market
   * @param day the day
   * @param request all orders so far
   * @return their trades
   */
  @PostMapping("/{market}/{day}/own")
  public DayResult own(
      @PathVariable String market,
      @PathVariable LocalDate day,
      @RequestBody OrdersRequest request) {
    return answer(() -> games.play(market, day, request.orders()));
  }

  /**
   * Ends a game and stores the results.
   *
   * @param principal the signed-in user
   * @param market key of the market
   * @param day the day
   * @param request all orders of the day
   * @return the finished games, newest first
   */
  @PostMapping("/{market}/{day}/own/finish")
  public List<GameView> finish(
      Principal principal,
      @PathVariable String market,
      @PathVariable LocalDate day,
      @RequestBody OrdersRequest request) {
    return answer(() -> GameView.of(games.finish(user(principal), market, day, request.orders())));
  }

  /** Turns the service's refusals into answers the screen can show. */
  private static <T> T answer(Supplier<T> call) {
    try {
      return call.get();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    } catch (ExchangeException e) {
      log.warn("Past day not loaded, the exchange did not answer: {}", e.getMessage());
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "Delta does not answer right now. Try again in a minute.");
    }
  }

  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
