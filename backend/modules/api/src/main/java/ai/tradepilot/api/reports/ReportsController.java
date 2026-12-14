package ai.tradepilot.api.reports;

import ai.tradepilot.backtest.mapreplay.MapReplayReport;
import ai.tradepilot.backtest.mapreplay.MapReplayService;
import ai.tradepilot.journal.execution.ExecutionQualityReport;
import ai.tradepilot.journal.execution.ExecutionQualityService;
import ai.tradepilot.journal.funnel.FunnelService;
import ai.tradepilot.journal.funnel.OpportunityFunnel;
import ai.tradepilot.journal.performance.GoLiveReadiness;
import ai.tradepilot.journal.performance.PerformanceReport;
import ai.tradepilot.journal.performance.PerformanceService;
import ai.tradepilot.signal.whatif.WhatIfReport;
import ai.tradepilot.signal.whatif.WhatIfService;
import java.security.Principal;
import java.util.Locale;
import java.util.UUID;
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
 * execution quality, the opportunity funnel and the trade-map replay on real-market candles. Read
 * only; nothing here changes how the autopilot trades.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportsController {

  private final PerformanceService performance;
  private final WhatIfService whatIf;
  private final ExecutionQualityService execution;
  private final FunnelService funnel;
  private final MapReplayService mapReplay;

  /**
   * @param performance builds the report and the readiness check
   * @param whatIf replays the AI's calls under other rules (ADR-0058)
   * @param execution measures fills, slippage and timings (ADR-0063)
   * @param funnel counts the opportunity funnel (ADR-0063)
   * @param mapReplay replays the AI's trade maps on real-market candles (ADR-0063)
   */
  public ReportsController(
      PerformanceService performance,
      WhatIfService whatIf,
      ExecutionQualityService execution,
      FunnelService funnel,
      MapReplayService mapReplay) {
    this.performance = performance;
    this.whatIf = whatIf;
    this.execution = execution;
    this.funnel = funnel;
    this.mapReplay = mapReplay;
  }

  /**
   * Execution quality: planned against filled prices, signal-to-order and order-to-fill times, fill
   * rate, reject reasons and fees.
   *
   * @param principal signed-in user
   * @param period {@code week}, {@code month}, {@code quarter} or {@code all}
   * @return the report
   * @throws ResponseStatusException 400 for an unknown period
   */
  @GetMapping("/execution")
  public ExecutionQualityReport execution(
      Principal principal, @RequestParam(defaultValue = "week") String period) {
    return execution.report(user(principal), period(period));
  }

  /**
   * The opportunity funnel: reads, trade-map ideas, triggers, signals, allowed checks, orders,
   * fills and wins, and where ideas dropped out.
   *
   * @param principal signed-in user
   * @param period {@code week}, {@code month}, {@code quarter} or {@code all}
   * @return the funnel
   * @throws ResponseStatusException 400 for an unknown period
   */
  @GetMapping("/funnel")
  public OpportunityFunnel funnel(
      Principal principal, @RequestParam(defaultValue = "week") String period) {
    return funnel.funnel(user(principal), period(period));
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
   * @return win rate, expectancy, profit factor, drawdown, per-instrument lines, equity curve and
   *     discipline record
   * @throws ResponseStatusException 400 for an unknown period
   */
  @GetMapping("/performance")
  public PerformanceReport performance(
      Principal principal, @RequestParam(defaultValue = "month") String period) {
    return performance.report(user(principal), period(period));
  }

  /**
   * The go-live readiness check.
   *
   * @param principal signed-in user
   * @return ready or not, check by check
   */
  @GetMapping("/go-live")
  public GoLiveReadiness goLive(Principal principal) {
    return performance.readiness(user(principal));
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
