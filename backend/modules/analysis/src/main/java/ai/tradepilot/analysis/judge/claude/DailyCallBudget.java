package ai.tradepilot.analysis.judge.claude;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Counts AI calls per UTC day and refuses calls above the limit: a hard ceiling on AI spend if a
 * bug or a misconfiguration ever made the pipeline loop. Thread-safe.
 */
final class DailyCallBudget {

  private final int limit;
  private final Clock clock;
  private LocalDate day;
  private int used;

  /**
   * @param limit calls allowed per UTC day
   * @param clock time source
   */
  DailyCallBudget(int limit, Clock clock) {
    this.limit = limit;
    this.clock = clock;
  }

  /**
   * Takes one call from today's budget.
   *
   * @return {@code true} if the call may go ahead
   */
  synchronized boolean tryAcquire() {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    if (!today.equals(day)) {
      day = today;
      used = 0;
    }
    if (used >= limit) {
      return false;
    }
    used++;
    return true;
  }

  /** Returns the daily limit. */
  int limit() {
    return limit;
  }
}
