package ai.tradepilot.api.backtest;

import ai.tradepilot.backtest.BacktestBusyException;
import ai.tradepilot.backtest.BacktestRequest;
import ai.tradepilot.backtest.BacktestRun;
import ai.tradepilot.backtest.BacktestService;
import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.common.domain.TradingStyle;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Backtests (Phase 3a, ADR-0027): run one on stored candles with the live rules or "what if"
 * changes, list past runs, reopen one, and see every strategy version. A run never changes a live
 * setting and never calls the AI.
 */
@RestController
@RequestMapping("/api/v1")
public class BacktestController {

  private static final Logger log = LoggerFactory.getLogger(BacktestController.class);
  private static final int MAX_LIST = 100;

  private final BacktestService backtests;

  /**
   * @param backtests runs and stores backtests
   */
  public BacktestController(BacktestService backtests) {
    this.backtests = backtests;
  }

  /**
   * Runs a backtest and returns it with every trade. Takes about a second.
   *
   * @param principal signed-in user
   * @param request what to test
   * @return the stored run
   * @throws ResponseStatusException 400 for an invalid request, 409 when another backtest is
   *     running, 422 when too few candles are stored
   */
  @PostMapping("/backtests")
  @ResponseStatus(HttpStatus.CREATED)
  public BacktestDetailView run(Principal principal, @RequestBody BacktestRequest request) {
    UUID user = user(principal);
    BacktestRun run;
    try {
      run = backtests.run(user, request);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (BacktestBusyException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    } catch (IllegalStateException e) {
      log.info("Backtest refused for {}: {}", user, e.getMessage());
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }
    return detail(run);
  }

  /**
   * Past runs, newest first, without their trades.
   *
   * @param principal signed-in user
   * @param limit maximum rows, 1 to 100
   * @return summaries
   */
  @GetMapping("/backtests")
  public List<BacktestSummaryView> list(
      Principal principal, @RequestParam(defaultValue = "20") int limit) {
    if (limit < 1 || limit > MAX_LIST) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIST);
    }
    return backtests.recent(user(principal), limit).stream()
        .map(BacktestSummaryView::from)
        .toList();
  }

  /**
   * One past run with every trade and the rules it used.
   *
   * @param principal signed-in user
   * @param id run id
   * @return the run
   * @throws ResponseStatusException 404 when it does not exist or belongs to someone else
   */
  @GetMapping("/backtests/{id}")
  public BacktestDetailView get(Principal principal, @PathVariable long id) {
    return backtests
        .find(user(principal), id)
        .map(this::detail)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such backtest"));
  }

  /**
   * The rules a backtest uses now (the starting point for "what if" changes).
   *
   * @param principal signed-in user
   * @param symbol instrument symbol
   * @param style style to show, or the instrument's current one
   * @return the live rules
   */
  @GetMapping("/backtests/live-strategy")
  public StrategyConfig liveStrategy(
      Principal principal,
      @RequestParam String symbol,
      @RequestParam(required = false) String style) {
    try {
      return backtests.liveStrategy(
          user(principal),
          symbol.toUpperCase(java.util.Locale.ROOT),
          style == null || style.isBlank() ? null : TradingStyle.parse(style));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Every strategy version, newest first.
   *
   * @return versions
   */
  @GetMapping("/strategy-versions")
  public List<StrategyVersionView> versions() {
    return backtests.versions().stream().map(StrategyVersionView::from).toList();
  }

  /** The run with its strategy version. */
  private BacktestDetailView detail(BacktestRun run) {
    return BacktestDetailView.from(run, backtests.version(run.strategyVersionId()).orElse(null));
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
