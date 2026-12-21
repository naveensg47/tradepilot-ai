package ai.tradepilot.api.reports;

import ai.tradepilot.backtest.forward.ForwardReport;
import ai.tradepilot.backtest.forward.ForwardReports;
import ai.tradepilot.backtest.forward.ForwardSettings;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The signed-in trader's forward evidence report (ADR-0102, ADR-0107): read-only, never cached,
 * scoped to the caller's own checks. Accepts only configured instruments and 7, 14 or 30 days.
 */
@RestController
public class ForwardController {
  private final ForwardReports reports;
  private final ForwardSettings settings;

  /**
   * @param reports builds the report
   * @param settings which instruments are observed
   */
  public ForwardController(ForwardReports reports, ForwardSettings settings) {
    this.reports = reports;
    this.settings = settings;
  }

  /**
   * One instrument's forward report.
   *
   * @param principal the signed-in user (their id is the principal name)
   * @param symbol a configured instrument, for example "XAUTUSD"
   * @param days 7, 14 or 30
   * @return the report; 401 without a valid user, 400 for another instrument or window
   */
  @GetMapping("/api/v1/reports/forward")
  public ResponseEntity<ForwardReport> forward(
      Principal principal,
      @RequestParam String symbol,
      @RequestParam(defaultValue = "7") int days) {
    UUID user;
    if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    try {
      user = UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
    if (!settings.accepts(symbol) || !List.of(7, 14, 30).contains(days))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(reports.report(user, symbol, days));
  }
}
