package ai.tradepilot.backtest.research.search;

import ai.tradepilot.backtest.research.history.HistoryCoverage;
import java.util.List;

/**
 * What a finished strategy search found (ADR-0030).
 *
 * @param coverage history used per instrument and candle size
 * @param windows training and unseen months per instrument
 * @param tested strategies tried
 * @param candidates the best per instrument, style and family, best first within each style
 * @param durationMs how long the search took
 * @param playbooks regime playbooks per instrument, style and candle size, best first within each
 *     style (ADR-0032); {@code null} in searches stored before playbooks existed
 */
public record SearchResult(
    List<HistoryCoverage> coverage,
    List<SearchWindow> windows,
    int tested,
    List<CandidateResult> candidates,
    long durationMs,
    List<PlaybookResult> playbooks) {}
