package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.insights.OwnerOnly;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.tradereview.TradeReviewRepository;
import ai.tradepilot.signal.tradereview.TradeReviewSettings;
import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * What the autopilot learned from its closed trades (ADR-0135). Only for the exchange owner, whose
 * trades they are.
 */
@RestController
@RequestMapping("/api/v1/autopilot")
public class TradeReviewController {

  private final TradeReviewRepository reviews;
  private final TradeReviewSettings settings;
  private final ExchangeOwner owner;
  private final Clock clock;

  /**
   * @param reviews stored reviews
   * @param settings whether reviews are written
   * @param owner the only account allowed here
   * @param clock time source
   */
  public TradeReviewController(
      TradeReviewRepository reviews,
      TradeReviewSettings settings,
      ExchangeOwner owner,
      Clock clock) {
    this.reviews = reviews;
    this.settings = settings;
    this.owner = owner;
    this.clock = clock;
  }

  /**
   * The reviews of trades closed in the last days, and what keeps repeating in them.
   *
   * @param days 1 to 90; default 30, the period the AI itself is shown
   * @param principal the signed-in account, which must be the exchange owner
   * @return the reviews
   * @throws ResponseStatusException 400 for days outside 1 to 90, 403 for another account
   */
  @GetMapping("/trade-reviews")
  public TradeReviewsView reviews(
      @RequestParam(defaultValue = "30") int days, Principal principal) {
    OwnerOnly.require(owner, principal);
    if (days < 1 || days > 90) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be between 1 and 90");
    }
    return TradeReviewsView.from(
        settings.enabled(),
        days,
        reviews.findSince(owner.id().orElseThrow(), clock.instant().minus(Duration.ofDays(days))),
        settings.followFor().toHours());
  }
}
