package ai.tradepilot.api.insights;

import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.secondlook.SecondLookReport;
import ai.tradepilot.signal.secondlook.SecondLookRepository;
import ai.tradepilot.signal.secondlook.SecondLookSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The AI's second looks before entering and how the skipped trades would have ended (ADR-0134).
 * Requires a signed-in user, like the rest of AI Insights.
 */
@RestController
@RequestMapping("/api/v1/insights")
public class SecondLookController {

  private final SecondLookRepository looks;
  private final SecondLookSettings settings;
  private final AiLedSettings costs;
  private final Clock clock;

  /**
   * @param looks stored looks
   * @param settings whether the look is on
   * @param costs round-trip costs per market
   * @param clock time source
   */
  public SecondLookController(
      SecondLookRepository looks, SecondLookSettings settings, AiLedSettings costs, Clock clock) {
    this.looks = looks;
    this.settings = settings;
    this.costs = costs;
    this.clock = clock;
  }

  /**
   * The looks of the last days.
   *
   * @param days 1 to 90; default 30
   * @return what was checked, skipped and how it ended
   * @throws ResponseStatusException 400 for days outside 1 to 90
   */
  @GetMapping("/second-looks")
  public SecondLooksView secondLooks(@RequestParam(defaultValue = "30") int days) {
    if (days < 1 || days > 90) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be between 1 and 90");
    }
    Instant since = clock.instant().minus(Duration.ofDays(days));
    return SecondLooksView.from(
        settings.enabled(),
        SecondLookReport.of(looks.findSince(since), since, days, costs::costOf),
        costs::costOf);
  }
}
