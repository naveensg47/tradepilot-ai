package ai.tradepilot.api.research;

import ai.tradepilot.signal.basis.StrategyRecord;
import ai.tradepilot.signal.basis.StrategyRecordReader;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * How often each strategy won in the account's own trades (ADR-0139 amendment 1), the AI's own
 * ideas included. Read-only; requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/strategy-records")
public class StrategyRecordsController {

  private final StrategyRecordReader records;

  /**
   * @param records adds up the closed trades
   */
  public StrategyRecordsController(StrategyRecordReader records) {
    this.records = records;
  }

  /**
   * Every strategy with a closed trade.
   *
   * @param principal signed-in user
   * @return one entry per strategy, market and trade type, most money made first
   */
  @GetMapping
  public List<StrategyRecord> all(Principal principal) {
    try {
      return records.all(UUID.fromString(principal.getName()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
