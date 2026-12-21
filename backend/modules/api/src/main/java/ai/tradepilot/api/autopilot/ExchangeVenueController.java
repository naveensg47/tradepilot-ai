package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.PasswordConfirmation;
import ai.tradepilot.execution.autopilot.ExchangeVenueService;
import java.security.Principal;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Which Delta account the app trades on: the testnet or the trader's real account (ADR-0109).
 *
 * <p>Switching to the real account needs the password typed again, because from then on every trade
 * the autopilot sends (with "Real orders" on) is real money. Switching back to the testnet needs
 * nothing extra: it only lowers risk. Either way, a switch waits until no autopilot trade is open.
 */
@RestController
@RequestMapping("/api/v1/autopilot/venue")
public class ExchangeVenueController {

  private static final Logger log = LoggerFactory.getLogger(ExchangeVenueController.class);

  private final ExchangeVenueService venues;
  private final PasswordConfirmation passwords;

  /**
   * @param venues the switch and its rules
   * @param passwords checks the password before real money
   */
  public ExchangeVenueController(ExchangeVenueService venues, PasswordConfirmation passwords) {
    this.venues = venues;
    this.passwords = passwords;
  }

  /**
   * The account in use and whether the other one can be chosen now.
   *
   * @param principal signed-in user
   * @return the state
   */
  @GetMapping
  public VenueView venue(Principal principal) {
    return VenueView.from(venues.status(Accounts.of(principal)), null);
  }

  /**
   * Switches the Delta account, at once.
   *
   * @param principal signed-in user
   * @param body the account to use and, for the real account, the password
   * @return the new state, with the new account's balance when Delta answered
   * @throws ResponseStatusException 400 for an unknown account or a wrong password (not 401, which
   *     would sign the trader out), 409 when the switch is not possible now
   */
  @PutMapping
  public VenueView switchVenue(Principal principal, @RequestBody SwitchRequest body) {
    UUID user = Accounts.of(principal);
    ExchangeVenue target;
    try {
      target = ExchangeVenue.valueOf(String.valueOf(body.venue()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "venue must be TESTNET or LIVE");
    }
    if (target == ExchangeVenue.LIVE && !passwords.matches(user, body.password())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wrong password.");
    }
    try {
      ExchangeVenueService.Switched result = venues.switchTo(user, target);
      log.info("Delta account for user {} is now {}", user, target);
      return VenueView.from(result.status(), Decimals.text(result.balance()));
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }

  /**
   * Body of {@code PUT}.
   *
   * @param venue TESTNET or LIVE
   * @param password the account password; needed only for LIVE
   */
  public record SwitchRequest(String venue, String password) {

    /** Never prints the password. */
    @Override
    public String toString() {
      return "SwitchRequest[venue=" + venue + ", password=****]";
    }
  }

  /**
   * What the page shows.
   *
   * @param venue TESTNET or LIVE: the account in use
   * @param testnet whether the account in use is a test exchange (no real money)
   * @param testnetKey whether a testnet key is set up
   * @param liveKey whether a real-account key is set up
   * @param liveAllowed whether this server allows real money at all
   * @param openTrades autopilot trades still open; a switch waits for them
   * @param blocker why the other account cannot be chosen now; null when it can
   * @param balance the new account's balance right after a switch, else null
   */
  public record VenueView(
      String venue,
      boolean testnet,
      boolean testnetKey,
      boolean liveKey,
      boolean liveAllowed,
      int openTrades,
      String blocker,
      String balance) {

    /** Builds the view from the service state. */
    static VenueView from(ExchangeVenueService.Status s, String balance) {
      return new VenueView(
          s.venue().name(),
          s.testnet(),
          s.testnetKey(),
          s.liveKey(),
          s.liveAllowed(),
          s.openTrades(),
          s.blocker(),
          balance);
    }
  }
}
