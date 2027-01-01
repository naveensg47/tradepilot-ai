package ai.tradepilot.api.pastday;

import ai.tradepilot.backtest.pastday.DayMarket;
import ai.tradepilot.backtest.pastday.PastDayAi;
import ai.tradepilot.backtest.pastday.PastDayAiView;
import ai.tradepilot.backtest.pastday.PastDayService;
import ai.tradepilot.backtest.pastday.PastDayView;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Trading a past day as if it were happening now (ADR-0200). The strategies replay for free; the AI
 * costs money, so its cost is shown first and only a POST starts it.
 */
@RestController
@RequestMapping("/api/v1/past-days")
public class PastDayController {

  private final PastDayService days;
  private final PastDayAi ai;

  /**
   * @param days plays the days
   * @param ai lets the AI trade them
   */
  public PastDayController(PastDayService days, PastDayAi ai) {
    this.days = days;
    this.ai = ai;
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

  /** Turns the service's refusals into answers the screen can show. */
  private static <T> T answer(Supplier<T> call) {
    try {
      return call.get();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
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
