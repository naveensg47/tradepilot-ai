package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The AI asked about one past day (ADR-0200).
 *
 * <p><b>Table {@code past_day_ai}</b> (Flyway V88). Why it exists: the answers cost money and come
 * minutes to hours later, so they must survive a restart, count in the daily AI cap and never be
 * paid for twice.
 *
 * @param id database id
 * @param userId who started it
 * @param market key of the market
 * @param day the day
 * @param everyMinutes minutes between two questions
 * @param questions how many questions
 * @param status where it stands
 * @param model the model that answers
 * @param version tag of its instructions
 * @param providerId the AI service's id, or {@code null} before it is sent
 * @param expectedUsd cost shown before the start
 * @param costUsd real cost, or {@code null} until the answers are in
 * @param sentAt when it was sent, or {@code null}
 * @param note what it waits for or ended with, in plain words, or {@code null}
 * @param answers the answers, empty until they are in
 */
public record PastDayRun(
    long id,
    UUID userId,
    String market,
    LocalDate day,
    int everyMinutes,
    int questions,
    Status status,
    String model,
    String version,
    String providerId,
    BigDecimal expectedUsd,
    BigDecimal costUsd,
    Instant sentAt,
    String note,
    List<DayAnswer> answers) {

  /** Where a run stands. */
  public enum Status {
    /** Waits for room in today's AI budget. */
    WAITING,
    /** Sent; the AI is answering. */
    ASKED,
    /** The answers are in. */
    DONE,
    /** Stopped by the user; answers given before still count. */
    STOPPED,
    /** No answers. */
    FAILED
  }

  /** Copies the answers. */
  public PastDayRun {
    answers = answers == null ? List.of() : List.copyOf(answers);
  }
}
