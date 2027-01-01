package ai.tradepilot.api.insights;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.api.market.MarketContextView;
import ai.tradepilot.api.market.NewsView;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import ai.tradepilot.tracker.SignalEvent;
import java.time.Instant;
import java.util.List;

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
 * @param tracker steps of the signal's paper trade, oldest first (empty for a skip)
 * @param checklist the signal's pre-trade checklist with every item (Phase 2b); null for a skip or
 *     a signal made before the score existed
 * @param news headlines, Fear and Greed and upcoming events the AI was shown (Phase 3b); null when
 *     none was available or the decision is older
 * @param priceAction what the chart showed (ADR-0035): structure, last candle, key levels and the
 *     setup; null when not read or the decision is older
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
    PlanView plan,
    List<TrackerEventView> tracker,
    ChecklistView checklist,
    NewsView news,
    PriceActionSnapshot priceAction) {

  /**
   * Converts a decision.
   *
   * @param d the decision
   * @param basis what its signal is based on, or {@code null}
   * @param trade the signed-in account's own order from it, or {@code null}
   * @param check what the safety checks said for that account, or {@code null}
   * @param events its signal's tracker steps
   * @param news news the AI was shown, or {@code null}
   */
  public static DecisionDetailView from(
      Decision d,
      StrategyBasis basis,
      DecisionTradeView trade,
      DecisionCheckView check,
      List<SignalEvent> events,
      MarketNews news) {
    return new DecisionDetailView(
        DecisionSummaryView.from(d, basis, trade, check),
        d.regimeReason(),
        d.skipDetail(),
        Decimals.text(d.closePrice()),
        d.indicators(),
        d.derivatives() == null ? null : MarketContextView.from(d.symbol(), d.derivatives()),
        d.judgement(),
        d.aiCall(),
        d.promptVersion(),
        d.signal() == null ? null : PlanView.from(d.signal()),
        events.stream().map(TrackerEventView::from).toList(),
        d.signal() == null || d.signal().checklist() == null
            ? null
            : ChecklistView.from(d.signal().checklist()),
        news == null ? null : NewsView.from(d.symbol(), news),
        d.priceAction());
  }

  /**
   * One step of the signal's paper trade.
   *
   * @param type ACTIVATED, TARGET1-3, STOPPED, EXPIRED or TIMED_OUT
   * @param price price of the step
   * @param at when it happened
   * @param source LIVE or CANDLE_REPLAY
   */
  public record TrackerEventView(String type, String price, Instant at, String source) {

    /** Converts a stored event. */
    static TrackerEventView from(SignalEvent e) {
      return new TrackerEventView(
          e.type().name(), Decimals.text(e.price()), e.at(), e.source().name());
    }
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
   * @param status tracker state: NEW, ACTIVE, EXPIRED, STOPPED, TARGET_HIT or TIMED_OUT
   * @param bestTarget highest target reached (0-3)
   * @param activatedAt when the price reached the entry
   * @param closedAt when the paper trade ended
   * @param exitPrice price it ended at
   * @param resultR result in R
   * @param maxFavourableR furthest favourable move in R
   * @param maxAdverseR furthest adverse move in R
   * @param adoptedStrategy id of the adopted strategy that made the plan (ADR-0031), null when the
   *     trading style's own rules made it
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
      String status,
      int bestTarget,
      Instant activatedAt,
      Instant closedAt,
      String exitPrice,
      String resultR,
      String maxFavourableR,
      String maxAdverseR,
      String adoptedStrategy) {

    /** Converts a signal. */
    static PlanView from(TradeSignal s) {
      SignalTracking t = s.tracking();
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
          t.status().name(),
          t.bestTarget(),
          t.activatedAt(),
          t.closedAt(),
          Decimals.text(t.exitPrice()),
          Decimals.text(t.resultR()),
          Decimals.text(t.maxFavourableR()),
          Decimals.text(t.maxAdverseR()),
          s.strategy() == null ? null : s.strategy().candidateId());
    }
  }
}
