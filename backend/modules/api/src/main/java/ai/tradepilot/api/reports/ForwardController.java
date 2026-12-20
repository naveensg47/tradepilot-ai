package ai.tradepilot.api.reports;

import ai.tradepilot.backtest.forward.ForwardReport;
import ai.tradepilot.backtest.forward.ForwardReports;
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

@RestController
public class ForwardController {
  private final ForwardReports reports;

  public ForwardController(ForwardReports reports) {
    this.reports = reports;
  }

  @GetMapping("/api/v1/reports/forward")
  public ResponseEntity<ForwardReport> forward(
      Principal principal,
      @RequestParam String symbol,
      @RequestParam(defaultValue = "7") int days) {
    UUID user;
    try {
      user = UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
    if (!List.of("BTCUSD", "XAUTUSD").contains(symbol) || !List.of(7, 14, 30).contains(days))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(reports.report(user, symbol, days));
  }
}
