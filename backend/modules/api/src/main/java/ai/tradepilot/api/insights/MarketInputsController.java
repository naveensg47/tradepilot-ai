package ai.tradepilot.api.insights;

import ai.tradepilot.context.alerts.NewsAlert;
import ai.tradepilot.context.alerts.NewsAlertService;
import ai.tradepilot.context.inputs.MarketInputs;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The live market inputs the AI sees at each read (ADR-0047): order book liquidity, the dollar,
 * yields, crude and high-impact news alerts. Requires a signed-in user, like the rest of AI
 * Insights.
 */
@RestController
@RequestMapping("/api/v1/insights/market-inputs")
public class MarketInputsController {

  private final MarketInputs inputs;
  private final NewsAlertService alerts;
  private final Clock clock;

  /**
   * @param inputs joins every input
   * @param alerts the news alerts, for the structured list
   * @param clock time source
   */
  public MarketInputsController(MarketInputs inputs, NewsAlertService alerts, Clock clock) {
    this.inputs = inputs;
    this.alerts = alerts;
    this.clock = clock;
  }

  /**
   * The inputs for one instrument now.
   *
   * @param symbol instrument, default XAUTUSD
   * @return the lines the AI would see and the current alerts
   */
  @GetMapping
  public MarketInputsView now(@RequestParam(defaultValue = "XAUTUSD") String symbol) {
    Instant now = clock.instant();
    return new MarketInputsView(
        symbol,
        now,
        inputs.lines(symbol),
        alerts.alerts(now).stream().map(AlertView::from).toList());
  }

  /**
   * The inputs as the screen shows them.
   *
   * @param symbol instrument
   * @param at when they were read
   * @param lines the lines the AI sees, each starting with "- "
   * @param alerts high-impact releases coming up or just out
   */
  public record MarketInputsView(
      String symbol, Instant at, List<String> lines, List<AlertView> alerts) {}

  /**
   * One news alert.
   *
   * @param country currency, for example USD
   * @param title release name
   * @param time release time
   * @param forecast expected value, or blank
   * @param previous last value, or blank
   * @param state UPCOMING or JUST_RELEASED
   * @param minutes minutes until or since the release
   */
  public record AlertView(
      String country,
      String title,
      Instant time,
      String forecast,
      String previous,
      String state,
      long minutes) {

    /**
     * Maps the domain alert.
     *
     * @param a the alert
     * @return the view
     */
    static AlertView from(NewsAlert a) {
      return new AlertView(
          a.event().country(),
          a.event().title(),
          a.event().time(),
          a.event().forecast(),
          a.event().previous(),
          a.state().name(),
          a.minutes());
    }
  }
}
