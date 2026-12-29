package ai.tradepilot.api.reports;

import ai.tradepilot.backtest.forward.DecisionAudit;
import ai.tradepilot.backtest.forward.ForwardSettings;
import ai.tradepilot.common.exchange.ExchangeVenue;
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
 * The signed-in trader's decision audit (ADR-0174): read-only, never cached, scoped to the caller's
 * own checks. Accepts only configured instruments and 1 or 7 days.
 */
@RestController
public class DecisionAuditController {
  private final DecisionAudit reports;
  private final ForwardSettings settings;

  /**
   * @param reports builds the report
   * @param settings which instruments are observed
   */
  public DecisionAuditController(DecisionAudit reports, ForwardSettings settings) {
    this.reports = reports;
    this.settings = settings;
  }

  /** Configured markets with known costs, in operator preference order. */
  @GetMapping("/api/v1/reports/decision-audit/markets")
  public List<String> markets(Principal principal) {
    if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    return settings.symbols().stream().filter(settings::accepts).distinct().toList();
  }

  /**
   * One instrument's decision audit.
   *
   * @param principal the signed-in user (their id is the principal name)
   * @param symbol a configured instrument, for example "XAUTUSD"
   * @param venue one explicit Delta account
   * @param days 1 or 7 India calendar days
   * @return the report; 401 without a valid user, 400 for another instrument or window
   */
  @GetMapping("/api/v1/reports/decision-audit")
  public ResponseEntity<DecisionAudit.Report> audit(
      Principal principal,
      @RequestParam String symbol,
      @RequestParam ExchangeVenue venue,
      @RequestParam(defaultValue = "7") int days) {
    UUID user;
    if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    try {
      user = UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
    if (!settings.accepts(symbol) || !List.of(1, 7).contains(days))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(reports.report(user, symbol, days, venue));
  }
}
