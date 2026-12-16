package ai.tradepilot.api.insights;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.review.DailyReviewService;
import java.security.Principal;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The nightly review and morning report (ADR-0043). Requires a signed-in user, like the rest of AI
 * Insights.
 */
@RestController
@RequestMapping("/api/v1/insights/daily-review")
public class DailyReviewController {

  private static final Logger log = LoggerFactory.getLogger(DailyReviewController.class);

  private final DailyReviewService reviews;
  private final ExchangeOwner owner;

  /**
   * @param reviews writes and reads the reviews
   * @param owner the only account allowed here (ADR-0071)
   */
  public DailyReviewController(DailyReviewService reviews, ExchangeOwner owner) {
    this.owner = owner;
    this.reviews = reviews;
  }

  /**
   * One day's review.
   *
   * @param date the day (yyyy-MM-dd); the newest review when left out
   * @return the review
   * @throws ResponseStatusException 403 for another account, 404 when it was not written
   * @param principal the signed-in account, which must be the exchange owner
   */
  @GetMapping
  public DailyReviewView review(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      Principal principal) {
    OwnerOnly.require(owner, principal);
    return reviews
        .find(date)
        .map(DailyReviewView::from)
        .orElseThrow(
            () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No review written yet"));
  }

  /**
   * Writes (or rewrites) a review now. Costs one AI call, inside the daily AI budget.
   *
   * @param date the day (yyyy-MM-dd); yesterday when left out
   * @return the new review
   * @throws ResponseStatusException 400 for today or a future day
   * @param principal the signed-in account, which must be the exchange owner
   */
  @PostMapping("/run")
  public DailyReviewView run(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      Principal principal) {
    OwnerOnly.require(owner, principal);
    LocalDate yesterday = reviews.yesterday();
    LocalDate day = date == null ? yesterday : date;
    if (day.isAfter(yesterday)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Only a day that is over can be reviewed");
    }
    log.info("Nightly review of {} asked for by hand", day);
    return DailyReviewView.from(reviews.review(day));
  }
}
