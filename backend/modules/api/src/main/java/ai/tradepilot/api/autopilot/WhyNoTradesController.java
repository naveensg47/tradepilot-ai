package ai.tradepilot.api.autopilot;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.style.StyleChoice;
import ai.tradepilot.signal.style.TradingStyleService;
import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * "Why no trades?" (ADR-0029): one read-only report that answers the trader's first question when
 * the autopilot stays quiet, from the stored decisions and pre-trade checks.
 */
@RestController
@RequestMapping("/api/v1/autopilot")
public class WhyNoTradesController {

  private static final Logger log = LoggerFactory.getLogger(WhyNoTradesController.class);

  /** Longest window the report covers. */
  static final int MAX_HOURS = 24 * 14;

  private final DecisionRepository decisions;
  private final PreTradeCheckRepository checks;
  private final TradingAccountService accounts;
  private final TradingStyleService styles;
  private final DailyAiBudget ai;
  private final Clock clock;

  /**
   * @param decisions stored decisions
   * @param checks stored pre-trade checks
   * @param accounts trading mode and exchange status
   * @param styles each instrument's trading style
   * @param ai today's AI spending
   * @param clock time source
   */
  public WhyNoTradesController(
      DecisionRepository decisions,
      PreTradeCheckRepository checks,
      TradingAccountService accounts,
      TradingStyleService styles,
      DailyAiBudget ai,
      Clock clock) {
    this.decisions = decisions;
    this.checks = checks;
    this.accounts = accounts;
    this.styles = styles;
    this.ai = ai;
    this.clock = clock;
  }

  /**
   * Builds the report.
   *
   * @param principal signed-in user
   * @param hours window length, 1 to 336; default 72
   * @return the report
   * @throws ResponseStatusException 400 for a bad window, 401 without a user
   */
  @GetMapping("/why-no-trades")
  public WhyNoTradesView whyNoTrades(
      Principal principal, @RequestParam(defaultValue = "72") int hours) {
    if (hours < 1 || hours > MAX_HOURS) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "hours must be between 1 and " + MAX_HOURS);
    }
    UUID user = userOf(principal);
    Instant since = clock.instant().minus(Duration.ofHours(hours));
    Map<String, String> styleBySymbol = new LinkedHashMap<>();
    for (StyleChoice c : styles.all()) {
      styleBySymbol.put(c.symbol(), c.style().name());
    }
    AiBudgetStatus budget = ai.status();
    WhyNoTradesView view =
        new WhyNoTradesView(
            since,
            hours,
            decisions.countOutcomes(since),
            checks.countResults(user, since),
            accounts.modeOf(user).name(),
            accounts.exchangeBlocker(user).orElse(null),
            styleBySymbol,
            budget.spentDollars(),
            budget.limitDollars());
    log.debug("Why-no-trades report for user {} over {} h: {}", user, hours, view.outcomes());
    return view;
  }

  /** Returns the signed-in user's id, or 401. */
  private static UUID userOf(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
