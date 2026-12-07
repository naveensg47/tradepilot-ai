package ai.tradepilot.api.insights;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.api.market.MarketContextView;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.TradeSignal;

/**
 * Everything about one decision for the AI Insights detail panel: what the system saw (regime,
 * indicators, funding and open interest), what the AI said, and what code decided.
 *
 * @param summary the list fields
 * @param regimeReason why the classifier chose the regime
 * @param skipDetail detail of a skip
 * @param closePrice close of the analysed candle
 * @param indicators indicator values the AI was shown
 * @param context funding and open interest the AI was shown
 * @param judgement the AI verdict, null if the AI was not asked or failed
 * @param ai model, tokens and latency of the AI call
 * @param promptVersion version of the AI prompt
 * @param plan the trade plan of a signal
 */
public record DecisionDetailView(
    DecisionSummaryView summary,
    String regimeReason,
    String skipDetail,
    String closePrice,
    IndicatorSnapshot indicators,
    MarketContextView context,
    SetupJudgement judgement,
    AiCallInfo ai,
    String promptVersion,
    PlanView plan) {

  /** Converts a decision. */
  public static DecisionDetailView from(Decision d) {
    return new DecisionDetailView(
        DecisionSummaryView.from(d),
        d.regimeReason(),
        d.skipDetail(),
        Decimals.text(d.closePrice()),
        d.indicators(),
        d.derivatives() == null ? null : MarketContextView.from(d.symbol(), d.derivatives()),
        d.judgement(),
        d.aiCall(),
        d.promptVersion(),
        d.signal() == null ? null : PlanView.from(d.signal()));
  }

  /**
   * The code-computed trade plan.
   *
   * @param direction LONG or SHORT
   * @param setupType kind of setup
   * @param entry entry price
   * @param stop stop-loss
   * @param target1 1R target
   * @param target2 2R target
   * @param target3 3R target
   * @param riskPerUnit entry-to-stop distance
   * @param rewardToRisk reward to the opposing swing level over risk
   * @param opposingLevel the swing level limiting the reward, null at a fresh extreme
   * @param contracts size in contracts for the reference equity
   * @param riskAmount money at risk if the stop is hit
   * @param notional position value
   * @param leverage notional over equity
   * @param referenceEquity equity the size was computed for
   * @param status lifecycle state
   */
  public record PlanView(
      String direction,
      String setupType,
      String entry,
      String stop,
      String target1,
      String target2,
      String target3,
      String riskPerUnit,
      String rewardToRisk,
      String opposingLevel,
      long contracts,
      String riskAmount,
      String notional,
      String leverage,
      String referenceEquity,
      String status) {

    /** Converts a signal. */
    static PlanView from(TradeSignal s) {
      return new PlanView(
          s.direction().name(),
          s.setupType().name(),
          Decimals.text(s.levels().entry()),
          Decimals.text(s.levels().stop()),
          Decimals.text(s.levels().target1()),
          Decimals.text(s.levels().target2()),
          Decimals.text(s.levels().target3()),
          Decimals.text(s.levels().riskPerUnit()),
          Decimals.text(s.levels().rewardToRisk()),
          Decimals.text(s.levels().opposingLevel()),
          s.size().contracts(),
          Decimals.text(s.size().riskAmount()),
          Decimals.text(s.size().notional()),
          Decimals.text(s.size().leverage()),
          Decimals.text(s.referenceEquity()),
          s.status());
    }
  }
}
