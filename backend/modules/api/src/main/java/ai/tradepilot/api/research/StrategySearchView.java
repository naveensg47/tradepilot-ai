package ai.tradepilot.api.research;

import ai.tradepilot.backtest.research.search.SearchRequest;
import ai.tradepilot.backtest.research.search.SearchResult;
import ai.tradepilot.backtest.research.search.SearchStatus;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import java.time.Instant;

/**
 * One strategy search for the web UI.
 *
 * @param id search id
 * @param status RUNNING, DONE or FAILED
 * @param request what was searched
 * @param progress the last progress line while running
 * @param result what it found, in the detail view when done
 * @param error why it failed
 * @param startedAt start
 * @param finishedAt end
 */
public record StrategySearchView(
    long id,
    SearchStatus status,
    SearchRequest request,
    String progress,
    SearchResult result,
    String error,
    Instant startedAt,
    Instant finishedAt) {

  /**
   * Builds the view.
   *
   * @param run a stored search
   * @return the view
   */
  public static StrategySearchView from(StrategySearchRun run) {
    return new StrategySearchView(
        run.id(),
        run.status(),
        run.request(),
        run.progress(),
        run.result(),
        run.error(),
        run.startedAt(),
        run.finishedAt());
  }
}
