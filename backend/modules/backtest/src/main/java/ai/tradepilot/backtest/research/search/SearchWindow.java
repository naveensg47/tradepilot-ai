package ai.tradepilot.backtest.research.search;

import java.time.Instant;

/**
 * The history one instrument was searched on.
 *
 * @param symbol instrument
 * @param from first candle close a strategy could trade
 * @param split where training ends and the unseen months begin
 * @param to end of the history
 */
public record SearchWindow(String symbol, Instant from, Instant split, Instant to) {}
