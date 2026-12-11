package ai.tradepilot.api.insights;

import ai.tradepilot.signal.scorecard.Scorecard;
import ai.tradepilot.signal.scorecard.ScorecardService;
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
   * The scorecard of the last days.
   *
   * @param days 1 to 90, default 7
   * @return totals per instrument and every call, newest first
   * @throws ResponseStatusException 400 for days outside 1 to 90
   */
  @GetMapping("/scorecard")
  public Scorecard scorecard(@RequestParam(defaultValue = "7") int days) {
    try {
      return scorecards.lastDays(days);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }
}
