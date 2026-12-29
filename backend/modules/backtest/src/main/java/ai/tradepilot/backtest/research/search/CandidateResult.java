package ai.tradepilot.backtest.research.search;

import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.PlaybookRegime;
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
 * @param regime for a regime playbook part (ADR-0032), the only market kind it trades in; {@code
 *     null} for a strategy that trades in every calm market
 * @param withTrendOnly in trending markets it only trades in the trend's direction; never {@code
 *     null}
 * @param byRegime its results split by the market kind at each signal; empty when the search had no
 *     regime labels (searches stored before ADR-0032 have {@code null})
 * @param robustness the realism and robustness checks behind the verdict (ADR-0067); {@code null}
 *     for searches stored before them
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
    List<CurvePoint> curve,
    PlaybookRegime regime,
    Boolean withTrendOnly,
    List<RegimeSplit> byRegime,
    RobustnessReport robustness) {

  /**
   * Treats a missing trend rule as "no": results stored before playbooks have none, and a missing
   * JSON value cannot become a primitive.
   */
  public CandidateResult {
    withTrendOnly = Boolean.TRUE.equals(withTrendOnly);
  }

  /** The same strategy after the comparison with luck (ADR-0150). */
  CandidateResult withLuck(Verdict newVerdict, RobustnessReport report) {
    return new CandidateResult(
        id,
        symbol,
        style,
        family,
        params,
        timeframe,
        stopPoints,
        targetPoints,
        breakEvenAtR,
        timeStopBars,
        training,
        unseen,
        recent,
        profitableQuarters,
        quarters,
        newVerdict,
        curve,
        regime,
        withTrendOnly,
        byRegime,
        report);
  }
}
