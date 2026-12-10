package ai.tradepilot.backtest.research.search;

import java.time.Instant;
import java.util.UUID;

/**
 * One stored strategy search.
 *
 * @param id search id
 * @param userId owner
 * @param status where it is
 * @param request what was asked (with defaults filled in)
 * @param progress the last progress line while running
 * @param result what it found, when done; {@code null} in summaries
 * @param error why it failed
 * @param startedAt start
 * @param finishedAt end, {@code null} while running
 */
public record StrategySearchRun(
    Long id,
    UUID userId,
    SearchStatus status,
    SearchRequest request,
    String progress,
    SearchResult result,
    String error,
    Instant startedAt,
    Instant finishedAt) {}
