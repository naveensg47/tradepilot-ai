package ai.tradepilot.backtest.research.search;

import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.SetupFamily;
import java.util.List;
import java.util.Map;

/**
 * One strategy found by a search, with its results (ADR-0030).
 *
 * @param id stable fingerprint of the rules; the same rules always get the same id
 * @param symbol instrument
 * @param style trading style
 * @param family setup family
 * @param params the family's parameters
 * @param timeframe candle size code, for example {@code 15m}
 * @param stopPoints stop distance, points
 * @param targetPoints target distance, points
 * @param breakEvenAtR profit in R that moves the stop to the entry; zero for never
 * @param timeStopBars candles a trade may stay open
 * @param training results on the months used to choose it
 * @param unseen results on the newest months, never used to choose
 * @param recent results on the last 90 days (part of the unseen months)
 * @param profitableQuarters quarters (with at least three trades) that ended positive
 * @param quarters quarters with at least three trades
 * @param verdict how it held up
 * @param curve running total in R over the whole history, sampled
 */
public record CandidateResult(
    String id,
    String symbol,
    TradingStyle style,
    SetupFamily family,
    Map<String, Integer> params,
    String timeframe,
    double stopPoints,
    double targetPoints,
    double breakEvenAtR,
    int timeStopBars,
    SliceStats training,
    SliceStats unseen,
    SliceStats recent,
    int profitableQuarters,
    int quarters,
    Verdict verdict,
    List<CurvePoint> curve) {}
