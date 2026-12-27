package ai.tradepilot.backtest.research.search;

import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.common.domain.TradingStyle;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * A regime playbook found by a search (ADR-0032): one strategy for trending markets and one for
 * sideways markets (either may be missing, meaning "stand aside then"), never trading in choppy
 * markets. Both parts share one candle size and one account, and were replayed <b>together</b>, one
 * trade at a time under the account's limits, exactly as the autopilot would run them.
 *
 * <p>Like single strategies, the parts and their combination are chosen on the training months only
 * and judged on the unseen months.
 *
 * @param id stable fingerprint of the parts
 * @param symbol instrument
 * @param style trading style
 * @param timeframe candle size code shared by the parts
 * @param trending the part for trending markets, or {@code null} to stand aside in trends
 * @param ranging the part for sideways markets, or {@code null} to stand aside sideways
 * @param training combined results on the training months
 * @param unseen combined results on the unseen months
 * @param recent combined results on the last 90 days
 * @param profitableQuarters quarters (with at least three trades) that ended positive
 * @param quarters quarters with at least three trades
 * @param verdict how the combination held up on the unseen months
 * @param curve combined running total in R, sampled
 * @param robustness the realism and robustness checks of the combination (ADR-0067); {@code null}
 *     for searches stored before them
 */
public record PlaybookResult(
    String id,
    String symbol,
    TradingStyle style,
    String timeframe,
    CandidateResult trending,
    CandidateResult ranging,
    SliceStats training,
    SliceStats unseen,
    SliceStats recent,
    int profitableQuarters,
    int quarters,
    Verdict verdict,
    List<CurvePoint> curve,
    RobustnessReport robustness) {

  /** The parts that exist, trending first. */
  public List<CandidateResult> parts() {
    return Stream.of(trending, ranging).filter(Objects::nonNull).toList();
  }

  /** The same playbook after the comparison with luck (ADR-0150), its parts judged too. */
  PlaybookResult withLuck(
      CandidateResult newTrending,
      CandidateResult newRanging,
      Verdict newVerdict,
      RobustnessReport report) {
    return new PlaybookResult(
        id,
        symbol,
        style,
        timeframe,
        newTrending,
        newRanging,
        training,
        unseen,
        recent,
        profitableQuarters,
        quarters,
        newVerdict,
        curve,
        report);
  }
}
