package ai.tradepilot.api.insights;

import ai.tradepilot.api.market.TimeRanges;
import ai.tradepilot.signal.scorecard.Scorecard;
import ai.tradepilot.signal.scorecard.ScorecardService;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The prediction scorecard: every call the autopilot made and how it turned out. Requires a
 * signed-in user, like the rest of AI Insights.
 */
@RestController
@RequestMapping("/api/v1/insights")
public class ScorecardController {

  private final ScorecardService scorecards;

  /**
   * @param scorecards builds the scorecard
   */
  public ScorecardController(ScorecardService scorecards) {
    this.scorecards = scorecards;
  }

  /**
   * The scorecard of the last days, or of an exact range when {@code from} is given.
   *
   * @param days 1 to 90, default 7; not used with {@code from}
   * @param from calls made from this moment on, inclusive (optional, ADR-0117)
   * @param to calls made before this moment (optional, only with {@code from})
   * @return totals per instrument and every call, newest first; an idea read twice at the same
   *     moment is there once
   * @throws ResponseStatusException 400 for days outside 1 to 90 or a range that ends before it
   *     starts
   */
  @GetMapping("/scorecard")
  public Scorecard scorecard(
      @RequestParam(defaultValue = "7") int days,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to) {
    try {
      Scorecard card =
          from == null && to == null
              ? scorecards.lastDays(days)
              : scorecards.between(TimeRanges.of(from, to));
      return card.countingRepeatsOnce();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }
}
