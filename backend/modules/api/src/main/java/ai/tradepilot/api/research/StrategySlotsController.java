package ai.tradepilot.api.research;

import ai.tradepilot.backtest.research.adopt.AdoptionService;
import ai.tradepilot.backtest.research.adopt.StrategyTrialService;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.signal.adopted.AdoptedStrategyRunner;
import ai.tradepilot.signal.adopted.StrategyTrades;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * How the strategies in the trader's scalp, intraday and swing slots are doing live (ADR-0136):
 * what the newest check of each found and what its real trades came to. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/adopted-strategies/live")
public class StrategySlotsController {

  private final AdoptionService adoptions;
  private final ObjectProvider<AdoptedStrategyRunner> runner;
  private final StrategyTrades trades;
  private final StrategyTrialService trials;
  private final ExchangeVenueSource venues;

  /**
   * @param adoptions strategies in use
   * @param runner runs them; absent while market data is switched off
   * @param trades results of their real trades
   * @param trials trials of new strategies
   * @param venues which Delta account is in use; only its trades count (ADR-0153)
   */
  public StrategySlotsController(
      AdoptionService adoptions,
      ObjectProvider<AdoptedStrategyRunner> runner,
      StrategyTrades trades,
      StrategyTrialService trials,
      ExchangeVenueSource venues) {
    this.adoptions = adoptions;
    this.runner = runner;
    this.trades = trades;
    this.trials = trials;
    this.venues = venues;
  }

  /**
   * One entry per strategy, or playbook part, in use.
   *
   * @param adoptedStrategyId the adoption
   * @param symbol instrument
   * @param style the slot
   * @param checkedAt when it was last checked, or {@code null} before the first check since the app
   *     started
   * @param note what that check found, or {@code null}
   * @param venue the Delta account the trades below were on: the one in use (ADR-0153)
   * @param open trades entering or running now
   * @param closed finished trades
   * @param wins finished trades with a profit after fees
   * @param pnl profit or loss of the finished trades after fees, in dollars
   * @param trial how its trial is going, or {@code null} when it is not on trial
   */
  public record LiveView(
      long adoptedStrategyId,
      String symbol,
      TradingStyle style,
      Instant checkedAt,
      String note,
      ExchangeVenue venue,
      int open,
      int closed,
      int wins,
      BigDecimal pnl,
      StrategyTrialService.Progress trial) {}

  /**
   * How every strategy in use is doing.
   *
   * @param principal signed-in user
   * @return one entry per strategy or playbook part in use
   */
  @GetMapping
  public List<LiveView> live(Principal principal) {
    UUID user = user(principal);
    List<AdoptedStrategy> inUse = adoptions.active(user);
    AdoptedStrategyRunner running = runner.getIfAvailable();
    List<AdoptedStrategyRunner.Check> checks = running == null ? List.of() : running.checks();
    ExchangeVenue venue = venues.current();
    List<StrategyTrades.Result> results =
        trades.results(inUse.stream().map(AdoptedStrategy::id).toList(), venue);
    Map<Long, StrategyTrialService.Progress> onTrial = trials.progress(user);
    return inUse.stream().map(a -> view(a, checks, venue, results, onTrial.get(a.id()))).toList();
  }

  /**
   * Ends a trial early: the strategy, or its whole playbook, trades from its next signal
   * (ADR-0148).
   *
   * @param principal signed-in user
   * @param id adoption id
   * @throws ResponseStatusException 404 when it is not on trial
   */
  @PostMapping("/{id}/start")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void startNow(Principal principal, @PathVariable long id) {
    if (!trials.startNow(user(principal), id)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This strategy is not on trial");
    }
  }

  /** Joins one adoption with its slot's newest check and its own results. */
  private static LiveView view(
      AdoptedStrategy a,
      List<AdoptedStrategyRunner.Check> checks,
      ExchangeVenue venue,
      List<StrategyTrades.Result> results,
      StrategyTrialService.Progress trial) {
    AdoptedStrategyRunner.Check check =
        checks.stream()
            .filter(c -> c.symbol().equals(a.symbol()) && c.style() == a.style())
            // A check of the strategy that was in the slot before says nothing about this one.
            .filter(c -> !c.at().isBefore(a.adoptedAt()))
            .findFirst()
            .orElse(null);
    StrategyTrades.Result result =
        results.stream()
            .filter(r -> r.adoptedStrategyId() == a.id())
            .findFirst()
            .orElse(new StrategyTrades.Result(a.id(), 0, 0, 0, BigDecimal.ZERO));
    return new LiveView(
        a.id(),
        a.symbol(),
        a.style(),
        check == null ? null : check.at(),
        check == null ? null : check.note(),
        venue,
        result.open(),
        result.closed(),
        result.wins(),
        result.pnl(),
        trial);
  }

  /** The signed-in user's id. */
  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
