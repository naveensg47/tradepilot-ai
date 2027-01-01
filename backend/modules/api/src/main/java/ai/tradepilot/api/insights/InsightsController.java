package ai.tradepilot.api.insights;

import ai.tradepilot.api.market.TimeRanges;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.tracker.SignalTrackingRepository;
import java.security.Principal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * AI Insights: every decision, taken or skipped. Requires a signed-in user (the security filter
 * chain denies anything outside the public market and auth paths).
 */
@RestController
@RequestMapping("/api/v1/insights")
public class InsightsController {

  private static final int MAX_LIMIT = 500;

  private final DecisionRepository decisions;
  private final SignalTrackingRepository tracking;
  private final StrategyBasisReader strategies;
  private final TradeRepository trades;
  private final PreTradeCheckRepository checks;

  /**
   * @param decisions decision store
   * @param tracking tracker steps of each signal
   * @param strategies the strategy each signal is based on (ADR-0129)
   * @param trades the orders placed from signals
   * @param checks what the safety checks said about each signal
   */
  public InsightsController(
      DecisionRepository decisions,
      SignalTrackingRepository tracking,
      StrategyBasisReader strategies,
      TradeRepository trades,
      PreTradeCheckRepository checks) {
    this.decisions = decisions;
    this.tracking = tracking;
    this.strategies = strategies;
    this.trades = trades;
    this.checks = checks;
  }

  /**
   * Lists the newest decisions, without the candles skipped because the market was closed: the AI
   * was never asked about those (ADR-0119, amendment 1).
   *
   * @param principal signed-in user, whose own orders are shown with the signals
   * @param symbol only this instrument (optional)
   * @param outcome only SIGNAL or SKIPPED (optional)
   * @param from only from this moment on, inclusive (optional, ADR-0117)
   * @param to only before this moment (optional)
   * @param limit maximum rows, 1 to 500
   * @return decisions, newest first
   */
  @GetMapping("/decisions")
  public List<DecisionSummaryView> decisions(
      Principal principal,
      @RequestParam(required = false) String symbol,
      @RequestParam(required = false) String outcome,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "100") int limit) {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIMIT);
    }
    DecisionOutcome filter = null;
    if (outcome != null && !outcome.isBlank()) {
      try {
        filter = DecisionOutcome.valueOf(outcome.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST, "outcome must be SIGNAL or SKIPPED");
      }
    }
    String normalised = symbol == null || symbol.isBlank() ? null : symbol.toUpperCase(Locale.ROOT);
    List<Decision> found =
        decisions.findRecentReads(normalised, filter, TimeRanges.of(from, to), limit);
    List<Long> signals = found.stream().filter(d -> d.signal() != null).map(Decision::id).toList();
    Map<Long, StrategyBasis> bases = strategies.byDecision(signals);
    Map<Long, DecisionTradeView> own = ownTrades(principal, signals);
    Map<Long, DecisionCheckView> checked = ownChecks(principal, signals);
    return found.stream()
        .map(d ->
            DecisionSummaryView.from(d, bases.get(d.id()), own.get(d.id()), checked.get(d.id())))
        .toList();
  }

  /**
   * One decision with all its inputs and the plan.
   *
   * @param principal signed-in user, whose own order is shown with the signal
   * @param id decision id
   * @return the decision
   * @throws ResponseStatusException 404 when it does not exist
   */
  @GetMapping("/decisions/{id}")
  public DecisionDetailView decision(Principal principal, @PathVariable long id) {
    return decisions
        .findById(id)
        .map(d ->
            DecisionDetailView.from(
                d,
                d.signal() == null ? null : strategies.byDecision(List.of(id)).get(id),
                d.signal() == null ? null : ownTrades(principal, List.of(id)).get(id),
                d.signal() == null ? null : ownChecks(principal, List.of(id)).get(id),
                d.signal() == null ? List.of() : tracking.findEvents(id),
                decisions.findNews(id).orElse(null)))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No decision " + id));
  }

  /** The signed-in account's own orders from these signals, by decision id. */
  private Map<Long, DecisionTradeView> ownTrades(Principal principal, List<Long> signals) {
    if (signals.isEmpty()) {
      return Map.of();
    }
    Map<Long, ManagedTrade> found = trades.byDecisions(userOf(principal), signals);
    Map<Long, ExchangeVenue> venues =
        trades.venuesOf(found.values().stream().map(ManagedTrade::id).toList());
    Map<Long, DecisionTradeView> out = new HashMap<>();
    found.forEach((decision, t) ->
        out.put(
            decision,
            DecisionTradeView.from(t, venues.getOrDefault(t.id(), ExchangeVenue.TESTNET))));
    return out;
  }

  /** What the safety checks said about these signals for the signed-in account, by decision id. */
  private Map<Long, DecisionCheckView> ownChecks(Principal principal, List<Long> signals) {
    if (signals.isEmpty()) {
      return Map.of();
    }
    Map<Long, DecisionCheckView> out = new HashMap<>();
    checks
        .byDecisions(userOf(principal), signals)
        .forEach((decision, c) -> out.put(decision, DecisionCheckView.from(c)));
    return out;
  }

  /** The signed-in account's id; 401 without a valid one. */
  private static UUID userOf(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
