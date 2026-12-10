package ai.tradepilot.backtest.research.search;

import ai.tradepilot.common.domain.TradingStyle;
import java.util.List;

/**
 * What to search; every field is optional.
 *
 * @param symbols instruments, default all followed ones
 * @param years years of history, 1 or 2 (default the maximum)
 * @param styles trading styles, default all
 */
public record SearchRequest(List<String> symbols, Integer years, List<TradingStyle> styles) {}
