package ai.tradepilot.backtest.research.search;

import ai.tradepilot.backtest.research.history.HistoryCoverage;
import java.util.List;

/**
 * What a finished strategy search found (ADR-0029).
 *
 * @param coverage history used per instrument and candle size
 * @param windows training and unseen months per instrument
 * @param tested strategies tried
 * @param candidates the best per instrument, style and family, best first within each style
 * @param durationMs how long the search took
 */
public record SearchResult(
    List<HistoryCoverage> coverage,
    List<SearchWindow> windows,
    int tested,
    List<CandidateResult> candidates,
    long durationMs) {}
