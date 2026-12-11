package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * The full record of one analysis at one candle close: what the system saw, what the AI said, what
 * code decided and why. Immutable and append-only, so any decision can be explained later.
 *
 * <p><b>Table {@code analysis_run}</b> (Flyway V5). Why it exists: every candle close of every
 * instrument produces exactly one row, taken or skipped, with its inputs and reason. AI Insights
 * lists these rows, the daily debrief (Phase 3) summarises them, and backtests compare against
 * them. Skipped rows matter as much as taken ones: they show the system being patient.
 *
 * @param id database id, {@code null} before it is saved
 * @param symbol instrument symbol
 * @param timeframe candle timeframe
 * @param candleOpenTime open time of the analysed candle (unique per symbol and timeframe)
 * @param decidedAt when the decision was made
 * @param closePrice close of the analysed candle
 * @param regime regime label, {@code null} if the analysis stopped before classifying
 * @param regimeReason why the classifier chose the label
 * @param indicators indicator values, {@code null} if not computed
 * @param derivatives funding and open interest, {@code null} if unavailable
 * @param outcome signal or skipped
 * @param skipReason why it was skipped, {@code null} for a signal
 * @param skipDetail human-readable detail of the skip
 * @param judgement the AI verdict, {@code null} when the AI was not asked or failed
 * @param aiCall audit facts of the AI call, {@code null} when none was made
 * @param promptVersion version of the AI prompt, {@code null} when the AI was not asked
 * @param signal the trade plan, only for outcome {@code SIGNAL}
 * @param bigPicture the 1 hour and 4 hour trends at the time (ADR-0033), {@code null} when the
 *     analysis stopped before reading them or for decisions stored before V20
 * @param priceAction the price action read (ADR-0035), {@code null} when switched off, when the
 *     analysis stopped before reading it, or for decisions stored before V22
 */
public record Decision(
    Long id,
    String symbol,
    Timeframe timeframe,
    Instant candleOpenTime,
    Instant decidedAt,
    BigDecimal closePrice,
    MarketRegime regime,
    String regimeReason,
    IndicatorSnapshot indicators,
    DerivativesStats derivatives,
    DecisionOutcome outcome,
    SkipReason skipReason,
    String skipDetail,
    SetupJudgement judgement,
    AiCallInfo aiCall,
    String promptVersion,
    TradeSignal signal,
    BigPicture bigPicture,
    PriceActionSnapshot priceAction) {

  /** Enforces that a signal has a plan and a skip has a reason. */
  public Decision {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(candleOpenTime, "candleOpenTime");
    Objects.requireNonNull(outcome, "outcome");
    if (outcome == DecisionOutcome.SIGNAL && (signal == null || skipReason != null)) {
      throw new IllegalArgumentException("A signal needs a plan and no skip reason");
    }
    if (outcome == DecisionOutcome.SKIPPED && (skipReason == null || signal != null)) {
      throw new IllegalArgumentException("A skip needs a reason and no plan");
    }
  }

  /**
   * A decision without a big-picture reading, for code written before ADR-0033.
   *
   * @see Decision the field descriptions
   */
  public Decision(
      Long id,
      String symbol,
      Timeframe timeframe,
      Instant candleOpenTime,
      Instant decidedAt,
      BigDecimal closePrice,
      MarketRegime regime,
      String regimeReason,
      IndicatorSnapshot indicators,
      DerivativesStats derivatives,
      DecisionOutcome outcome,
      SkipReason skipReason,
      String skipDetail,
      SetupJudgement judgement,
      AiCallInfo aiCall,
      String promptVersion,
      TradeSignal signal) {
    this(
        id,
        symbol,
        timeframe,
        candleOpenTime,
        decidedAt,
        closePrice,
        regime,
        regimeReason,
        indicators,
        derivatives,
        outcome,
        skipReason,
        skipDetail,
        judgement,
        aiCall,
        promptVersion,
        signal,
        null,
        null);
  }

  /**
   * A decision without a price action read, for code written before ADR-0035.
   *
   * @see Decision the field descriptions
   */
  public Decision(
      Long id,
      String symbol,
      Timeframe timeframe,
      Instant candleOpenTime,
      Instant decidedAt,
      BigDecimal closePrice,
      MarketRegime regime,
      String regimeReason,
      IndicatorSnapshot indicators,
      DerivativesStats derivatives,
      DecisionOutcome outcome,
      SkipReason skipReason,
      String skipDetail,
      SetupJudgement judgement,
      AiCallInfo aiCall,
      String promptVersion,
      TradeSignal signal,
      BigPicture bigPicture) {
    this(
        id,
        symbol,
        timeframe,
        candleOpenTime,
        decidedAt,
        closePrice,
        regime,
        regimeReason,
        indicators,
        derivatives,
        outcome,
        skipReason,
        skipDetail,
        judgement,
        aiCall,
        promptVersion,
        signal,
        bigPicture,
        null);
  }

  /** Returns a copy carrying the database id. */
  public Decision withId(long newId) {
    return new Decision(
        newId,
        symbol,
        timeframe,
        candleOpenTime,
        decidedAt,
        closePrice,
        regime,
        regimeReason,
        indicators,
        derivatives,
        outcome,
        skipReason,
        skipDetail,
        judgement,
        aiCall,
        promptVersion,
        signal,
        bigPicture,
        priceAction);
  }
}
