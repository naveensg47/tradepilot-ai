package ai.tradepilot.backtest.research.search;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of strategy searches. */
public interface StrategySearchRepository {

  /**
   * Stores a new running search.
   *
   * @param userId owner
   * @param request what is searched
   * @param startedAt start
   * @return its id
   */
  long create(UUID userId, SearchRequest request, Instant startedAt);

  /**
   * Updates the progress line of a running search.
   *
   * @param id search id
   * @param progress short text
   */
  void progress(long id, String progress);

  /**
   * Marks a search done with its result.
   *
   * @param id search id
   * @param result what it found
   * @param finishedAt end
   */
  void finish(long id, SearchResult result, Instant finishedAt);

  /**
   * Marks a search failed.
   *
   * @param id search id
   * @param error why
   * @param finishedAt end
   */
  void fail(long id, String error, Instant finishedAt);

  /**
   * Marks every running search failed, after a restart stopped them.
   *
   * @param finishedAt now
   * @return searches marked
   */
  int failRunning(Instant finishedAt);

  /**
   * One search with its result.
   *
   * @param userId owner
   * @param id search id
   * @return the search, or empty
   */
  Optional<StrategySearchRun> find(UUID userId, long id);

  /**
   * The newest finished search of any user, with its result: the app serves one trader, and the
   * strategy league (ADR-0201) has no signed-in user.
   *
   * @return the search, or empty before the first
   */
  Optional<StrategySearchRun> newestDone();

  /**
   * The newest searches, without results.
   *
   * @param userId owner
   * @param limit maximum rows
   * @return searches, newest first
   */
  List<StrategySearchRun> recent(UUID userId, int limit);

  /**
   * Deletes all but the newest {@code keep} searches.
   *
   * @param userId owner
   * @param keep searches kept
   * @return searches deleted
   */
  int prune(UUID userId, int keep);
}
