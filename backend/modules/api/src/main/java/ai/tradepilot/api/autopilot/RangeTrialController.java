package ai.tradepilot.api.autopilot;

import ai.tradepilot.signal.rangetrial.RangeTrial;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The sideways trial's card on the Trades page (ADR-0146): its switch, its own results and what
 * parks it. The trades themselves are in the normal trade list. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/range-trial")
public class RangeTrialController {

  private final RangeTrial trial;

  /**
   * @param trial the rule, its switch and its results
   */
  public RangeTrialController(RangeTrial trial) {
    this.trial = trial;
  }

  /**
   * The switch, the results and what each market's newest check found.
   *
   * @return the view
   */
  @GetMapping
  public RangeTrialView get() {
    RangeTrial.State s = trial.state();
    return new RangeTrialView(
        s.enabled(),
        s.parkedItself(),
        s.results().closed(),
        s.results().won(),
        s.results().money(),
        s.results().r(),
        s.open(),
        s.parkAtR(),
        s.reviewAfter(),
        s.markets().stream().map(m -> new MarketView(m.symbol(), m.note())).toList());
  }

  /**
   * Starts or parks the trial; a running trade keeps its stop, target and time limit.
   *
   * @param body for example {@code {"enabled": false}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when {@code enabled} is missing
   */
  @PutMapping
  public RangeTrialView change(@RequestBody ChangeRequest body) {
    if (body == null || body.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Say whether to switch on or off.");
    }
    trial.switchTo(body.enabled());
    return get();
  }

  /**
   * Body of a change.
   *
   * @param enabled {@code true} to let new trial trades start
   */
  public record ChangeRequest(Boolean enabled) {}

  /**
   * The card.
   *
   * @param enabled whether new trial trades may start
   * @param parkedItself whether it switched itself off because it lost too much
   * @param closed closed trades so far
   * @param won closed trades that made money after fees
   * @param money profit or loss after fees
   * @param resultR the same, in multiples of what one trade risks
   * @param open trades running or waiting for their entry
   * @param parkAtR losses, in multiples of a trade's risk, that park it
   * @param reviewAfter closed trades after which the trader should decide
   * @param markets what each market's newest check found
   */
  public record RangeTrialView(
      boolean enabled,
      boolean parkedItself,
      int closed,
      int won,
      BigDecimal money,
      BigDecimal resultR,
      int open,
      BigDecimal parkAtR,
      int reviewAfter,
      List<MarketView> markets) {}

  /**
   * One market.
   *
   * @param symbol instrument
   * @param note what the newest check found; {@code null} before the first one
   */
  public record MarketView(String symbol, String note) {}
}
