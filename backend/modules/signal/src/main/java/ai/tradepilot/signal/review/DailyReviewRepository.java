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
   * Loads the review of one day.
   *
   * @param day the day
   * @return the review, if written
   */
  Optional<DailyReview> find(LocalDate day);

  /**
   * Loads the newest review.
   *
   * @return the review, if any was written
   */
  Optional<DailyReview> latest();
}
