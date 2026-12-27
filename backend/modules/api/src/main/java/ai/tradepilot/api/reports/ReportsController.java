package ai.tradepilot.api.reports;

import ai.tradepilot.backtest.dayreplay.DayReplay;
import ai.tradepilot.backtest.dayreplay.DayReplayAsOf;
import ai.tradepilot.backtest.dayreplay.DayReplayService;
import ai.tradepilot.backtest.dayreplay.PlanComparison;
import ai.tradepilot.backtest.mapreplay.MapReplayReport;
import ai.tradepilot.backtest.mapreplay.MapReplayService;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.journal.execution.ExecutionQualityReport;
import ai.tradepilot.journal.execution.ExecutionQualityService;
import ai.tradepilot.journal.funnel.FunnelService;
import ai.tradepilot.journal.funnel.OpportunityFunnel;
import ai.tradepilot.journal.performance.GoLiveReadiness;
import ai.tradepilot.journal.performance.PerformanceReport;
import ai.tradepilot.journal.performance.PerformanceService;
import ai.tradepilot.journal.trace.CloseTrace;
import ai.tradepilot.journal.trace.CloseTraceService;
import ai.tradepilot.signal.baseline.BaselineComparison;
import ai.tradepilot.signal.baseline.BaselineComparisonService;
import ai.tradepilot.signal.whatif.WhatIfReport;
import ai.tradepilot.signal.whatif.WhatIfService;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The Reports page (Phase 5, ADR-0055): how the autopilot's trades did, and whether it has earned
 * real money yet, plus the "what if" replay of the AI's calls (ADR-0058). Phase A of ADR-0063 adds
 * execution quality, the opportunity funnel and the trade-map replay on real-market candles;
 * ADR-0066 adds the replay of one past day on the chart. Read only; nothing here changes how the
 * autopilot trades.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportsController {

  /** Exchange symbols are short upper-case codes, for example {@code XAUTUSD}. */
  private static final Pattern SYMBOL = Pattern.compile("[A-Z0-9]{2,20}");

  private final PerformanceService performance;
  private final WhatIfService whatIf;
  private final ExecutionQualityService execution;
  private final FunnelService funnel;
  private final MapReplayService mapReplay;
  private final DayReplayService dayReplay;
  private final ExchangeVenueSource venues;
  private CloseTraceService closeTrace;
  private BaselineComparisonService baseline;

  /**
   * @param performance builds the report and the readiness check
   * @param whatIf replays the AI's calls under other rules (ADR-0058)
   * @param execution measures fills, slippage and timings (ADR-0063)
   * @param funnel counts the opportunity funnel (ADR-0063)
   * @param mapReplay replays the AI's trade maps on real-market candles (ADR-0063)
   * @param dayReplay builds one past day for playback on the chart (ADR-0066)
   * @param venues which Delta account is in use, the one reports show first (ADR-0153)
   */
  public ReportsController(
      PerformanceService performance,
      WhatIfService whatIf,
      ExecutionQualityService execution,
      FunnelService funnel,
      MapReplayService mapReplay,
      DayReplayService dayReplay,
      ExchangeVenueSource venues) {
    this.performance = performance;
    this.whatIf = whatIf;
    this.execution = execution;
    this.funnel = funnel;
    this.mapReplay = mapReplay;
    this.dayReplay = dayReplay;
    this.venues = venues;
  }

  /**
   * Wires the close trace (R11). A setter, so the controller's tests written before it keep their
   * constructor.
   *
   * @param closeTrace builds the trace
   */
  @org.springframework.beans.factory.annotation.Autowired
  public void useCloseTrace(CloseTraceService closeTrace) {
    this.closeTrace = closeTrace;
  }

  /**
   * Wires the AI vs code baseline report (R16). A setter, like the close trace, so the controller's
   * older tests keep their constructor.
   *
   * @param baseline builds the comparison
   */
  @org.springframework.beans.factory.annotation.Autowired
  public void useBaseline(BaselineComparisonService baseline) {
    this.baseline = baseline;
  }

  /**
   * The AI against the code's own baseline (R16, ADR-0087): on the closes the AI answered, its
   * stance (enter, wait, reject) next to the price action reader's own setup, both scored, plus AI
   * answer times and prompt versions. Shared reads, like the scorecard; no account data.
   *
   * @param days 1 to 30, default 7
   * @return the comparison
   * @throws ResponseStatusException 400 when days is out of range
   */
  @GetMapping("/ai-baseline")
  public BaselineComparison aiBaseline(@RequestParam(defaultValue = "7") int days) {
    if (days < 1 || days > BaselineComparisonService.MAX_DAYS) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "days must be 1 to " + BaselineComparisonService.MAX_DAYS);
    }
    return baseline.lastDays(days);
  }

  /**
   * What became of each recent candle close (R11): the read and every trade-map idea it armed, each
   * ending in one stage (not read, passed, read failed, waiting, expired, replaced, not checked,
   * paper, vetoed, send failed, sent, not filled, filled) with its reason and time.
   *
   * @param principal signed-in user
   * @param symbol instrument, or empty for all
   * @param hours 1 to 72, default 24
   * @return traces, newest close first, at most 300
   * @throws ResponseStatusException 400 for a bad symbol or hours out of range
   */
  @GetMapping("/close-trace")
  public List<CloseTrace> closeTrace(
      Principal principal,
      @RequestParam(required = false) String symbol,
      @RequestParam(defaultValue = "24") int hours) {
    if (symbol != null && !symbol.isBlank() && !SYMBOL.matcher(symbol).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown instrument");
    }
    try {
      return closeTrace.lastHours(
          user(principal), symbol == null || symbol.isBlank() ? null : symbol, hours);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * One past day of one instrument for playback on the chart (ADR-0066): candles, the AI's plans
   * with what each would have done, the account's trades and every moment in time order. The first
   * request for a day may fetch its 1-minute history, so it can take a few seconds.
   *
   * @param principal signed-in user
   * @param symbol instrument, for example {@code XAUTUSD}
   * @param date the day in the trader's time zone, {@code yyyy-MM-dd}
   * @param asOf optional moment (R17): only what was known then is returned, no later candle,
   *     ending or hypothetical result
   * @return the day
   * @throws ResponseStatusException 400 for a bad symbol, a future day or one too far back
   */
  @GetMapping("/day-replay")
  public DayReplay dayReplay(
      Principal principal,
      @RequestParam String symbol,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant asOf) {
    DayReplay day = fullDay(principal, symbol, date);
    return asOf == null ? day : DayReplayAsOf.cut(day, asOf);
  }

  /**
   * Actual against hypothetical for every plan of one past day (R17, ADR-0088): what the plan rule
   * would have done left to expiry, after costs, next to what the account's trade from it really
   * did.
   *
   * @param principal signed-in user
   * @param symbol instrument
   * @param date the day in the trader's time zone
   * @return one row per plan
   * @throws ResponseStatusException 400 for a bad symbol, a future day or one too far back
   */
  @GetMapping("/day-replay/compare")
  public List<PlanComparison> dayReplayCompare(
      Principal principal,
      @RequestParam String symbol,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
    return PlanComparison.of(fullDay(principal, symbol, date));
  }

  /** Loads one full day, turning bad input into 400. */
  private DayReplay fullDay(Principal principal, String symbol, LocalDate date) {
    if (!SYMBOL.matcher(symbol).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown instrument");
    }
    try {
      return dayReplay.day(user(principal), symbol, date);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Execution quality: planned against filled prices, signal-to-order and order-to-fill times, fill
   * rate, reject reasons and fees.
   *
   * @param principal signed-in user
   * @param period {@code week}, {@code month}, {@code quarter} or {@code all}
   * @param venue {@code TESTNET} or {@code LIVE}; the account in use when left out (ADR-0153)
   * @return the report
   * @throws ResponseStatusException 400 for an unknown period or account
   */
  @GetMapping("/execution")
  public ExecutionQualityReport execution(
      Principal principal,
      @RequestParam(defaultValue = "week") String period,
      @RequestParam(required = false) ExchangeVenue venue) {
    return execution.report(user(principal), account(venue), period(period));
  }

  /**
   * The opportunity funnel: reads, trade-map ideas, triggers, signals, allowed checks, orders,
   * fills and wins, and where ideas dropped out.
   *
   * @param principal signed-in user
   * @param period {@code week}, {@code month}, {@code quarter} or {@code all}
   * @param venue {@code TESTNET} or {@code LIVE}; the account in use when left out (ADR-0153)
   * @return the funnel
   * @throws ResponseStatusException 400 for an unknown period or account
   */
  @GetMapping("/funnel")
  public OpportunityFunnel funnel(
      Principal principal,
      @RequestParam(defaultValue = "week") String period,
      @RequestParam(required = false) ExchangeVenue venue) {
    return funnel.funnel(user(principal), account(venue), period(period));
  }

  /**
   * Replays every trade-map idea of the last {@code days} days on real-market 1-minute candles,
   * after costs. The first run for a period fetches the candles, so it can take a minute. The ideas
   * are the autopilot's shared reads, so the replay is the same for every account.
   *
   * @param days 1 to {@code tradepilot.map-replay.max-days}; default 14
   * @return the replay
   * @throws ResponseStatusException 400 for days out of range, 409 while another replay runs
   */
  @PostMapping("/map-replay")
  public MapReplayReport mapReplay(@RequestParam(required = false) Integer days) {
    int chosen = days == null ? mapReplay.settings().defaultDays() : days;
    try {
      return mapReplay.run(chosen);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }

  /**
   * The "what if" report: the AI's finished calls replayed under other rules. The calls are the
   * autopilot's shared market reads, so the report is the same for every account.
   *
   * @param days 7, 14 or 30 (any 1 to 90 works)
   * @return scenarios in R and plain-language findings
   * @throws ResponseStatusException 400 for days outside 1 to 90
   */
  @GetMapping("/what-if")
  public WhatIfReport whatIf(@RequestParam(defaultValue = "7") int days) {
    if (days < 1 || days > 90) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be between 1 and 90");
    }
    return whatIf.lastDays(days);
  }

  /**
   * The performance report.
   *
   * @param principal signed-in user
   * @param period {@code week}, {@code month}, {@code quarter} or {@code all}
   * @param venue {@code TESTNET} or {@code LIVE}; the account in use when left out (ADR-0153)
   * @return win rate, expectancy, profit factor, drawdown, per-instrument lines, equity curve and
   *     discipline record
   * @throws ResponseStatusException 400 for an unknown period or account
   */
  @GetMapping("/performance")
  public PerformanceReport performance(
      Principal principal,
      @RequestParam(defaultValue = "month") String period,
      @RequestParam(required = false) ExchangeVenue venue) {
    return performance.report(user(principal), account(venue), period(period));
  }

  /**
   * The go-live readiness check, always on testnet trades only (ADR-0153).
   *
   * @param principal signed-in user
   * @return ready or not, check by check
   */
  @GetMapping("/go-live")
  public GoLiveReadiness goLive(Principal principal) {
    return performance.readiness(user(principal));
  }

  /** The Delta account asked for, or the one in use. */
  private ExchangeVenue account(ExchangeVenue asked) {
    return asked == null ? venues.current() : asked;
  }

  /** Parses a period name, or 400. */
  private static PerformanceService.Period period(String period) {
    try {
      return PerformanceService.Period.valueOf(period.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "period must be week, month, quarter or all");
    }
  }

  /** The signed-in user's id (the JWT subject). */
  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
