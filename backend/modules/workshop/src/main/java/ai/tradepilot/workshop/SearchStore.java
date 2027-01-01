package ai.tradepilot.workshop;

import java.time.Instant;
import java.util.Optional;

/** Stored searches. */
public interface SearchStore {

  /**
   * Stores a new running search.
   *
   * @param account key of the account
   * @param at now
   * @return its id
   */
  long start(String account, Instant at);

  /**
   * Updates the progress line.
   *
   * @param id the search
   * @param line short text
   */
  void progress(long id, String line);

  /**
   * Ends a search.
   *
   * @param id the search
   * @param status {@code DONE} or {@code FAILED}
   * @param line last line, or why it failed
   * @param report what it found, or {@code null}
   * @param at now
   */
  void end(long id, SearchRun.Status status, String line, SearchReport report, Instant at);

  /**
   * Marks searches that a restart interrupted as failed.
   *
   * @param at now
   */
  void failRunning(Instant at);

  /**
   * The newest search of an account.
   *
   * @param account key of the account
   * @return the search, or empty before the first
   */
  Optional<SearchRun> newest(String account);

  /**
   * The newest search of an account that has a report.
   *
   * @param account key of the account
   * @return the search, or empty before the first
   */
  Optional<SearchRun> newestDone(String account);
}
