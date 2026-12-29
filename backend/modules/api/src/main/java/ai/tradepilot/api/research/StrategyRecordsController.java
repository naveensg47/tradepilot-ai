package ai.tradepilot.api.research;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.signal.basis.StrategyRecord;
import ai.tradepilot.signal.basis.StrategyRecordReader;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
  private final ExchangeVenueSource venues;

  /**
   * @param records adds up the closed trades
   * @param venues which Delta account is in use (ADR-0153)
   */
  public StrategyRecordsController(StrategyRecordReader records, ExchangeVenueSource venues) {
    this.records = records;
    this.venues = venues;
  }

  /**
   * Every strategy with a closed trade on one Delta account.
   *
   * @param principal signed-in user
   * @param venue {@code TESTNET} or {@code LIVE}; the account in use when left out (ADR-0153)
   * @return one entry per strategy, market and trade type, most money made first
   */
  @GetMapping
  public List<StrategyRecord> all(
      Principal principal, @RequestParam(required = false) ExchangeVenue venue) {
    try {
      return records.all(
          UUID.fromString(principal.getName()), venue == null ? venues.current() : venue);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
