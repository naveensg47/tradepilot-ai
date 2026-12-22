package ai.tradepilot.api.insights;

import ai.tradepilot.signal.levelcalls.LevelCallService;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the AI expects at the next support and resistance, and how its earlier calls went
 * (ADR-0122). Requires a signed-in user, like the rest of AI Insights.
 */
@RestController
@RequestMapping("/api/v1/insights")
public class LevelCallController {

  private final LevelCallService calls;

  /**
   * @param calls the scored level calls
   */
  public LevelCallController(LevelCallService calls) {
    this.calls = calls;
  }

  /**
   * The level calls on one instrument.
   *
   * @param symbol instrument
   * @return open calls, settled calls and the record
   */
  @GetMapping("/level-calls")
  public LevelCallsView levelCalls(@RequestParam String symbol) {
    String wanted = symbol.toUpperCase(Locale.ROOT);
    return LevelCallsView.from(wanted, calls.days(), calls.recent(wanted));
  }
}
