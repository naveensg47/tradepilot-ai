package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stored questions to the AI about past days (ADR-0200). */
public interface PastDayRepository {

  /**
   * Stores a run that waits to be sent.
   *
   * @param run the run; its id is ignored
   * @param at now
   * @return its id, or empty when the same day is already being asked or answered the same way
   */
  Optional<Long> create(PastDayRun run, Instant at);

  /**
   * The newest run of a day.
   *
   * @param userId who started it
   * @param market key of the market
   * @param day the day
   * @return the run, or empty
   */
  Optional<PastDayRun> newest(UUID userId, String market, LocalDate day);

  /**
   * @return runs waiting to be sent, oldest first
   */
  List<PastDayRun> waiting();

  /**
   * @return runs that were sent and are not collected, stopped ones included, oldest first
   */
  List<PastDayRun> open();

  /**
   * Books the most a run can cost, before it is sent.
   *
   * @param id the run
   * @param reservedUsd the most it can cost
   * @param at now
   * @return {@code false} when it was stopped meanwhile
   */
  boolean reserve(long id, BigDecimal reservedUsd, Instant at);

  /**
   * Stores the AI service's id after sending.
   *
   * @param id the run
   * @param providerId the id
   */
  void sent(long id, String providerId);

  /**
   * Changes what a waiting run waits for.
   *
   * @param id the run
   * @param note in plain words
   */
  void note(long id, String note);

  /**
   * Stops a run; it stays open until what was answered is collected.
   *
   * @param id the run
   * @return {@code false} when it was over
   */
  boolean stop(long id);

  /**
   * Ends a run that was sent, or that could not be.
   *
   * @param id the run
   * @param status {@code DONE} or {@code FAILED}; a stopped run stays stopped
   * @param costUsd real cost, or {@code null} to keep the reserved one
   * @param answers the answers
   * @param note why it failed, or {@code null}
   * @param at now
   */
  void end(
      long id,
      PastDayRun.Status status,
      BigDecimal costUsd,
      List<DayAnswer> answers,
      String note,
      Instant at);
}
