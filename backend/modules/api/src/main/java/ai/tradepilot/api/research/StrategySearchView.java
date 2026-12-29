package ai.tradepilot.api.research;

import ai.tradepilot.backtest.research.search.SearchRequest;
import ai.tradepilot.backtest.research.search.SearchResult;
import ai.tradepilot.backtest.research.search.SearchStatus;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.common.strategy.StrategyNickname;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * One strategy search for the web UI.
 *
 * @param id search id
 * @param status RUNNING, DONE or FAILED
 * @param request what was searched
 * @param progress the last progress line while running
 * @param result what it found, in the detail view when done
 * @param names each found strategy's and playbook's own name by its id (ADR-0139); empty without a
 *     result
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
    Map<String, String> names,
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
        names(run.result()),
        run.error(),
        run.startedAt(),
        run.finishedAt());
  }

  /** Names every strategy and playbook of a result. */
  private static Map<String, String> names(SearchResult result) {
    Map<String, String> names = new HashMap<>();
    if (result != null) {
      result.candidates().forEach(c -> names.put(c.id(), StrategyNickname.of(c.style(), c.id())));
      if (result.playbooks() != null) {
        result.playbooks().forEach(p -> names.put(p.id(), StrategyNickname.of(p.style(), p.id())));
      }
    }
    return names;
  }
}
