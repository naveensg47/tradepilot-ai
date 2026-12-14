package ai.tradepilot.api.reports;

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The Reports page (Phase 5, ADR-0055): how the autopilot's trades did, and whether it has earned
 * real money yet, plus the "what if" replay of the AI's calls (ADR-0058). Read only; every number
 * comes from the trades the account already has.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportsController {

  private final PerformanceService performance;
  private final WhatIfService whatIf;

  /**
   * @param performance builds the report and the readiness check
   * @param whatIf replays the AI's calls under other rules (ADR-0058)
   */
  public ReportsController(PerformanceService performance, WhatIfService whatIf) {
    this.performance = performance;
    this.whatIf = whatIf;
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
    PerformanceService.Period chosen;
    try {
      chosen = PerformanceService.Period.valueOf(period.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "period must be week, month, quarter or all");
    }
    return performance.report(user(principal), chosen);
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

  /** The signed-in user's id (the JWT subject). */
  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
