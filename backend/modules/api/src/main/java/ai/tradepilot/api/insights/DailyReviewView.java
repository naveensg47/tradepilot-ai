package ai.tradepilot.api.insights;

import ai.tradepilot.signal.review.DailyReview;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The nightly review as the app shows it (ADR-0043): the morning report and its parts. The facts
 * given to the AI and the token counts stay on the server.
 *
 * @param reviewDate the day reviewed, in the trader's time zone
 * @param zone that time zone
 * @param calls calls made that day
 * @param wins calls that ended in profit
 * @param losses calls that ended in a loss
 * @param netPoints points won minus points lost
 * @param summary how the day went, or {@code null} when the AI did not write it
 * @param lessons lessons for today's reads
 * @param lessonsByAi {@code true} when the AI wrote the lessons
 * @param report the whole morning report, ready to read
 * @param createdAt when it was written
 */
public record DailyReviewView(
    LocalDate reviewDate,
    String zone,
    int calls,
    int wins,
    int losses,
    String netPoints,
    String summary,
    List<String> lessons,
    boolean lessonsByAi,
    String report,
    Instant createdAt) {

  /**
   * Builds the view.
   *
   * @param r the stored review
   * @return the view
   */
  static DailyReviewView from(DailyReview r) {
    return new DailyReviewView(
        r.reviewDate(),
        r.zone(),
        r.calls(),
        r.wins(),
        r.losses(),
        r.netPoints().stripTrailingZeros().toPlainString(),
        r.summary(),
        r.lessons(),
        r.lessonsByAi(),
        r.report(),
        r.createdAt());
  }
}
