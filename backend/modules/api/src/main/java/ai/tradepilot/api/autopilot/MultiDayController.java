package ai.tradepilot.api.autopilot;

import ai.tradepilot.signal.multiday.MultiDayBreakouts;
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
 * The multi-day breakouts card on the Trades page (ADR-0130): the switch and the prices each market
 * must close beyond. The trades themselves are in the normal trade list. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/multi-day")
public class MultiDayController {

  private final MultiDayBreakouts breakouts;

  /**
   * @param breakouts the rule and its switch
   */
  public MultiDayController(MultiDayBreakouts breakouts) {
    this.breakouts = breakouts;
  }

  /**
   * The switch and what each market waits for.
   *
   * @return the view
   */
  @GetMapping
  public MultiDayView get() {
    return new MultiDayView(
        breakouts.enabled(),
        breakouts.maxOpen(),
        breakouts.markets().stream()
            .map(m ->
                new MarketView(
                    m.symbol(), m.buyAbove(), m.sellBelow(), m.startsInPauses(), m.note()))
            .toList());
  }

  /**
   * Switches new multi-day trades on or off; a running one keeps its stop and target.
   *
   * @param body for example {@code {"enabled": false}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when {@code enabled} is missing
   */
  @PutMapping
  public MultiDayView change(@RequestBody ChangeRequest body) {
    if (body == null || body.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Say whether to switch on or off.");
    }
    breakouts.switchTo(body.enabled());
    return get();
  }

  /**
   * Body of a change.
   *
   * @param enabled {@code true} to let new multi-day trades start
   */
  public record ChangeRequest(Boolean enabled) {}

  /**
   * The card.
   *
   * @param enabled whether new multi-day trades may start
   * @param maxOpen most open at once over all markets
   * @param markets what each market waits for
   */
  public record MultiDayView(boolean enabled, int maxOpen, List<MarketView> markets) {}

  /**
   * One market.
   *
   * @param symbol instrument
   * @param buyAbove an hourly close above this starts a buy; {@code null} with too little history
   * @param sellBelow an hourly close below this starts a sell; {@code null} with too little history
   * @param startsInPauses whether a trade may also start at weekends and on holidays
   * @param note what the newest hourly check found; {@code null} before the first one
   */
  public record MarketView(
      String symbol,
      BigDecimal buyAbove,
      BigDecimal sellBelow,
      boolean startsInPauses,
      String note) {}
}
