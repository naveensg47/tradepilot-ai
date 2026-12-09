package ai.tradepilot.signal.targetcheck;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The target check for one instrument (ADR-0025).
 *
 * @param symbol instrument symbol
 * @param points the point target checked
 * @param from start of the period
 * @param to end of the period (setups whose holding time had not ended are left out)
 * @param trendSetups one row per signal candle size: every candle close in a trending regime, taken
 *     in the trend's direction with the code's stop, one setup at a time. These are the setups the
 *     AI is asked about, not trades it took
 * @param signals the AI's real signals in the period, replayed with their own entry and stop
 */
public record TargetCheckReport(
    String symbol,
    BigDecimal points,
    Instant from,
    Instant to,
    List<TargetCheckRow> trendSetups,
    TargetCheckRow signals) {}
