package ai.tradepilot.signal.review;

import java.time.LocalDate;
import java.util.Optional;

/** Stores the nightly reviews (ADR-0043), one per day. */
public interface DailyReviewRepository {

  /**
   * Stores a review, replacing any earlier one of the same day.
   *
   * @param review the review
   * @return it with its id
   */
  DailyReview save(DailyReview review);

  /**
   * Loads the review of one day, if the current exchange owner may use it (IR-02).
   *
   * @param day the day
   * @return the review, if written
   */
  Optional<DailyReview> find(LocalDate day);

  /**
   * Loads the newest review the current exchange owner may use (IR-02): one taught by no one's
   * private inputs, or by the owner's own.
   *
   * @return the review, if any was written
   */
  Optional<DailyReview> latest();
}
