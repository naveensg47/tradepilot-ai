package ai.tradepilot.api.insights;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.TradeSignal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * One row of the decision list on AI Insights, and a marker on the Instrument detail chart.
 *
 * @param id decision id
 * @param symbol instrument symbol
 * @param timeframe candle timeframe code
 * @param candleOpenTime open time of the analysed candle
 * @param decidedAt when the decision was made
 * @param outcome SIGNAL or SKIPPED
 * @param regime regime label, may be null
 * @param skipReason why it was skipped, null for a signal
 * @param headline one line for the list: the AI's reasoning or the skip detail
 * @param direction LONG or SHORT for a signal
 * @param conviction AI conviction 1-5, when the AI judged
 * @param entry entry price of a signal
 * @param stop stop-loss of a signal
 * @param target1 first target of a signal
 * @param target2 second target of a signal
 * @param target3 third target of a signal
 * @param rewardToRisk reward-to-risk of a signal
 * @param signalStatus tracker state of a signal (NEW, ACTIVE, STOPPED...)
 * @param resultR result in R once the signal's paper trade closed
 * @param aiSummary the AI's one-sentence plain-language summary; null when the AI was not asked or
 *     the decision predates prompt {@code setup-judge-v2}
 * @param resultUsd result in USD for the reference account once the paper trade closed (result in R
 *     times the money at risk), so a trader sees "won 100 USD" instead of "+2R"
 * @param checklistScore pre-trade checklist score 0-100 of a signal (Phase 2b); null for a skip or
 *     an older signal
 * @param checklistLine the score as one line, for example "Score 78 · trend ✓ R:R ✓ ... news n/a"
 * @param bigPicture the bigger trend at the time, UP, DOWN or MIXED (ADR-0033); null when not read
 * @param bigPictureDetail each bigger candle size's trend, for example "1h up, 4h down"
 * @param aiLatencyMillis positive AI call duration, null for missing or ambiguous timing
 * @param strategy the strategy a signal, or an idea a rule stopped, is based on (ADR-0129); null
 *     when the AI suggested no trade
 * @param paperExit price the signal's paper trade ended at; null while it runs or without a fill
 * @param trade the signed-in account's own order from this signal; null when there was none
 * @param check what the safety checks said for the signed-in account; null when never checked
 */
public record DecisionSummaryView(
    long id,
    String symbol,
    String timeframe,
    Instant candleOpenTime,
    Instant decidedAt,
    String outcome,
    String regime,
    String skipReason,
    String headline,
    String direction,
    Integer conviction,
    String entry,
    String stop,
    String target1,
    String target2,
    String target3,
    String rewardToRisk,
    String signalStatus,
    String resultR,
    String aiSummary,
    String resultUsd,
    Integer checklistScore,
    String checklistLine,
    String bigPicture,
    String bigPictureDetail,
    Long aiLatencyMillis,
    StrategyBasis strategy,
    String paperExit,
    DecisionTradeView trade,
    DecisionCheckView check) {

  /**
   * Converts a decision.
   *
   * @param d the decision
   * @param basis what its signal is based on; {@code null} for a skip, where the AI's own
   *     suggestion is named when it made one
   * @param trade the signed-in account's own order from it, or {@code null}
   * @param check what the safety checks said for that account, or {@code null}
   * @return the row
   */
  public static DecisionSummaryView from(
      Decision d, StrategyBasis basis, DecisionTradeView trade, DecisionCheckView check) {
    TradeSignal s = d.signal();
    String headline =
        d.judgement() != null && (s != null || d.skipDetail() == null)
            ? d.judgement().reasoning()
            : d.skipDetail();
    return new DecisionSummaryView(
        d.id(),
        d.symbol(),
        d.timeframe().code(),
        d.candleOpenTime(),
        d.decidedAt(),
        d.outcome().name(),
        d.regime() == null ? null : d.regime().name(),
        d.skipReason() == null ? null : d.skipReason().name(),
        headline,
        s == null ? null : s.direction().name(),
        d.judgement() == null ? null : d.judgement().conviction(),
        s == null ? null : Decimals.text(s.levels().entry()),
        s == null ? null : Decimals.text(s.levels().stop()),
        s == null ? null : Decimals.text(s.levels().target1()),
        s == null ? null : Decimals.text(s.levels().target2()),
        s == null ? null : Decimals.text(s.levels().target3()),
        s == null ? null : Decimals.text(s.levels().rewardToRisk()),
        s == null ? null : s.tracking().status().name(),
        s == null ? null : Decimals.text(s.tracking().resultR()),
        d.judgement() == null ? null : d.judgement().summary(),
        s == null ? null : Decimals.text(resultUsd(s)),
        s == null || s.checklist() == null ? null : s.checklist().score(),
        s == null || s.checklist() == null ? null : s.checklist().line(),
        d.bigPicture() == null ? null : d.bigPicture().overall().name(),
        d.bigPicture() == null ? null : d.bigPicture().plain(),
        d.aiCall() == null || d.aiCall().latencyMillis() <= 0 ? null : d.aiCall().latencyMillis(),
        basis != null ? basis : StrategyBasis.suggested(d.judgement()),
        s == null ? null : Decimals.text(s.tracking().exitPrice()),
        trade,
        check);
  }

  /**
   * Money won or lost by a closed paper trade on the reference account.
   *
   * @param s the signal
   * @return result in USD rounded to cents, or {@code null} while the trade is open
   */
  static BigDecimal resultUsd(TradeSignal s) {
    BigDecimal r = s.tracking().resultR();
    if (r == null || s.size().riskAmount() == null) {
      return null;
    }
    return r.multiply(s.size().riskAmount()).setScale(2, RoundingMode.HALF_UP);
  }
}
