package ai.tradepilot.api.insights;

import ai.tradepilot.api.market.TimeRanges;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.tracker.SignalTrackingRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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

  /**
   * @param decisions decision store
   * @param tracking tracker steps of each signal
   */
  public InsightsController(DecisionRepository decisions, SignalTrackingRepository tracking) {
    this.decisions = decisions;
    this.tracking = tracking;
  }

  /**
   * Lists the newest decisions.
   *
   * @param symbol only this instrument (optional)
   * @param outcome only SIGNAL or SKIPPED (optional)
   * @param from only from this moment on, inclusive (optional, ADR-0117)
   * @param to only before this moment (optional)
   * @param limit maximum rows, 1 to 500
   * @return decisions, newest first
   */
  @GetMapping("/decisions")
  public List<DecisionSummaryView> decisions(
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
    return decisions.findRecent(normalised, filter, TimeRanges.of(from, to), limit).stream()
        .map(DecisionSummaryView::from)
        .toList();
  }

  /**
   * One decision with all its inputs and the plan.
   *
   * @param id decision id
   * @return the decision
   * @throws ResponseStatusException 404 when it does not exist
   */
  @GetMapping("/decisions/{id}")
  public DecisionDetailView decision(@PathVariable long id) {
    return decisions
        .findById(id)
        .map(d ->
            DecisionDetailView.from(
                d,
                d.signal() == null ? List.of() : tracking.findEvents(id),
                decisions.findNews(id).orElse(null)))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No decision " + id));
  }
}
