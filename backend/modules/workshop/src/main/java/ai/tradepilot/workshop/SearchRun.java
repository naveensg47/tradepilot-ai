package ai.tradepilot.workshop;

import java.time.Instant;

/**
 * One stored search.
 *
 * @param id database id
 * @param account key of the account
 * @param status where it is
 * @param progress newest progress line, or why it failed
 * @param startedAt when it started
 * @param finishedAt when it ended, or {@code null}
 * @param report what it found, or {@code null} until it is done
 */
public record SearchRun(
    long id,
    String account,
    Status status,
    String progress,
    Instant startedAt,
    Instant finishedAt,
    SearchReport report) {

  /** Where a search is. */
  public enum Status {
    /** It is working. */
    RUNNING,
    /** It has a report. */
    DONE,
    /** It stopped without one. */
    FAILED
  }
}
