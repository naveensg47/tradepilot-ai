package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.autopilot.AutopilotStatusView.HolidayView;
import ai.tradepilot.risk.quiet.HolidayMode;
import ai.tradepilot.risk.quiet.QuietMarketSettings;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.signal.pipeline.MarketHoursSettings;
import ai.tradepilot.signal.pipeline.WeekendPrep;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Settings › Quiet markets: the holiday guard (ADR-0119), the weekend gap prep (ADR-0120) and scalp
 * to swing (ADR-0121). Requires a signed-in user; changes apply at once.
 */
@RestController
@RequestMapping("/api/v1/autopilot/quiet-markets")
public class QuietMarketsController {

  /** Holidays listed ahead. */
  private static final int UPCOMING = 4;

  private final QuietMarkets quiet;
  private final WeekendPrep prep;
  private final MarketHoursSettings hours;
  private final Clock clock;

  /**
   * @param quiet the switches and the holiday guard
   * @param prep when each market's weekend starts
   * @param hours the markets that close at the weekend
   * @param clock time source
   */
  public QuietMarketsController(
      QuietMarkets quiet, WeekendPrep prep, MarketHoursSettings hours, Clock clock) {
    this.quiet = quiet;
    this.prep = prep;
    this.hours = hours;
    this.clock = clock;
  }

  /**
   * The switches, the next holidays and the next weekend of each market that has one.
   *
   * @return the view
   */
  @GetMapping
  public QuietMarketsView get() {
    return view(quiet.settings());
  }

  /**
   * Changes one or more switches; a missing field keeps its value.
   *
   * @param body for example {@code {"holidayMode": "PAUSE"}}
   * @return the view after the change
   * @throws ResponseStatusException 400 for an empty body
   */
  @PutMapping
  public QuietMarketsView change(@RequestBody ChangeRequest body) {
    if (body == null
        || body.holidayMode() == null
            && body.weekendPrep() == null
            && body.scalpToSwing() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nothing to change.");
    }
    QuietMarketSettings now = quiet.settings();
    return view(
        quiet.change(
            new QuietMarketSettings(
                body.holidayMode() == null ? now.holidayMode() : body.holidayMode(),
                body.weekendPrep() == null ? now.weekendPrep() : body.weekendPrep(),
                body.scalpToSwing() == null ? now.scalpToSwing() : body.scalpToSwing())));
  }

  /** Builds the view. */
  private QuietMarketsView view(QuietMarketSettings s) {
    Instant now = clock.instant();
    List<WeekendView> weekends =
        hours.weekly().keySet().stream()
            .sorted()
            .flatMap(symbol ->
                prep.weekend(symbol, now).stream()
                    .map(w ->
                        new WeekendView(
                            symbol,
                            w.close().minus(prep.settings().lead()),
                            w.close(),
                            w.reopen())))
            .toList();
    return new QuietMarketsView(
        s.holidayMode().name(),
        s.weekendPrep(),
        s.scalpToSwing(),
        HolidayView.from(quiet.holidayAt(now).orElse(null)),
        quiet.upcoming(now, UPCOMING).stream().map(HolidayView::from).toList(),
        weekends);
  }

  /**
   * Body of a change; {@code null} keeps a value.
   *
   * @param holidayMode AUTO, HALF_SIZE, PAUSE or OFF
   * @param weekendPrep the weekend gap prep on or off
   * @param scalpToSwing scalp to swing on or off
   */
  public record ChangeRequest(HolidayMode holidayMode, Boolean weekendPrep, Boolean scalpToSwing) {}

  /**
   * The Quiet markets settings page.
   *
   * @param holidayMode AUTO, HALF_SIZE, PAUSE or OFF
   * @param weekendPrep whether gold trades are made ready for the weekend gap
   * @param scalpToSwing whether a strong scalp's last part may run on as a swing
   * @param holiday the holiday running now, or null
   * @param upcoming the next holidays, soonest first; empty when the guard is off
   * @param weekends the weekend each closing market is in or heading for
   */
  public record QuietMarketsView(
      String holidayMode,
      boolean weekendPrep,
      boolean scalpToSwing,
      HolidayView holiday,
      List<HolidayView> upcoming,
      List<WeekendView> weekends) {}

  /**
   * One market's weekend.
   *
   * @param symbol instrument
   * @param prepFrom when the prep starts, while it is on
   * @param closesAt the market's last close, holidays included
   * @param reopensAt when it opens again
   */
  public record WeekendView(String symbol, Instant prepFrom, Instant closesAt, Instant reopensAt) {}
}
