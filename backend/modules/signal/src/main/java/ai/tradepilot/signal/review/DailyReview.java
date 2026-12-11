package ai.tradepilot.signal.review;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * One day's review: the numbers, the AI's lessons and the morning report (ADR-0043).
 *
 * <p><b>Table {@code daily_review}</b> (Flyway V26). Why it exists: the autopilot should get better
 * every day. Each morning it reviews yesterday's calls; the lessons are kept so the next reads can
 * use them, the report so the trader can read it, and the AI tokens so the daily AI budget counts
 * this call after a restart. One row per day.
 *
 * @param id database id, {@code null} before it is stored
 * @param reviewDate the day reviewed, in the trader's time zone
 * @param zone that time zone
 * @param windowStart start of the day, inclusive
 * @param windowEnd end of the day, exclusive
 * @param calls calls made that day
 * @param wins calls that ended in profit
 * @param losses calls that ended in a loss
 * @param netPoints points won minus points lost
 * @param summary how the day went, in plain words
 * @param lessons lessons for the next reads
 * @param lessonsByAi {@code true} when the AI wrote them, {@code false} when the code did (no key,
 *     budget used up, or the call failed)
 * @param report the morning report, ready to read
 * @param facts the facts the AI was given, for the audit
 * @param aiModel model that wrote it, or {@code null}
 * @param aiInputTokens prompt tokens billed (0 without a call)
 * @param aiOutputTokens answer tokens billed
 * @param createdAt when it was written
 */
public record DailyReview(
    Long id,
    LocalDate reviewDate,
    String zone,
    Instant windowStart,
    Instant windowEnd,
    int calls,
    int wins,
    int losses,
    BigDecimal netPoints,
    String summary,
    List<String> lessons,
    boolean lessonsByAi,
    String report,
    String facts,
    String aiModel,
    long aiInputTokens,
    long aiOutputTokens,
    Instant createdAt) {

  /** Requires the day and copies the lessons. */
  public DailyReview {
    Objects.requireNonNull(reviewDate, "reviewDate");
    Objects.requireNonNull(netPoints, "netPoints");
    Objects.requireNonNull(createdAt, "createdAt");
    lessons = lessons == null ? List.of() : List.copyOf(lessons);
  }
}
