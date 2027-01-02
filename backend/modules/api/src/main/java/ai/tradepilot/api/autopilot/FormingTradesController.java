package ai.tradepilot.api.autopilot;

import ai.tradepilot.signal.forming.FormingTrades;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Trades forming now" on Home (ADR-0210): the price that would start each strategy's next trade,
 * with its stop and target. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/forming")
public class FormingTradesController {

  private final FormingTrades forming;

  /**
   * @param forming works the trades out
   */
  public FormingTradesController(FormingTrades forming) {
    this.forming = forming;
  }

  /**
   * What is forming now.
   *
   * @return the trades within reach, nearest first
   */
  @GetMapping
  public FormingTrades.View get() {
    return forming.now();
  }
}
