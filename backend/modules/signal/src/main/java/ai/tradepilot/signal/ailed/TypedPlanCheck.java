package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.style.TradeTypes;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Checks the AI's own plan against the limits of the trade type it picked (ADR-0114), and records
 * the type on the accepted signal so the trade is held and trailed on that type's chart.
 *
 * <p>Used by the decision pipeline for a trade entered at the close, and by ready trades when their
 * trigger trades, so both paths judge a swing by the hourly chart and a scalp by the 5 minute one.
 */
@Component
public class TypedPlanCheck {

  private static final Logger log = LoggerFactory.getLogger(TypedPlanCheck.class);

  private final SetupEvaluator evaluator;
  private final AiLedRead aiLed;
  private final TradeTypes types;
  private final FrameAgreement frames;

  /**
   * Creates the check without the top-down scalp check, for tests.
   *
   * @param evaluator the code checks of an AI plan (side, stop range, targets, size)
   * @param aiLed the smallest first target per instrument
   * @param types each trade type's limits now
   */
  public TypedPlanCheck(SetupEvaluator evaluator, AiLedRead aiLed, TradeTypes types) {
    this(evaluator, aiLed, types, null);
  }

  /**
   * Creates the check.
   *
   * @param evaluator the code checks of an AI plan (side, stop range, targets, size)
   * @param aiLed the smallest first target per instrument
   * @param types each trade type's limits now
   * @param frames the 5m, 15m and 1h charts read together for a scalp (ADR-0116), or {@code null}
   */
  @Autowired
  public TypedPlanCheck(
      SetupEvaluator evaluator, AiLedRead aiLed, TradeTypes types, FrameAgreement frames) {
    this.evaluator = evaluator;
    this.aiLed = aiLed;
    this.types = types;
    this.frames = frames;
  }

  /**
   * Checks one AI plan with its trade type's limits.
   *
   * @param judgement the AI's answer, with its plan and trade type
   * @param entry the entry price
   * @param instrument contract specification
   * @param at the moment of the entry
   * @param readFrame the candle size the AI read
   * @param readAtr that size's average candle range at the read
   * @return the accepted signal with its trade type, or why it was rejected
   */
  public Evaluation check(
      SetupJudgement judgement,
      BigDecimal entry,
      Instrument instrument,
      Instant at,
      Timeframe readFrame,
      double readAtr) {
    String symbol = instrument.symbol();
    TradingStyle chosen = judgement.plan() == null ? null : judgement.plan().style();
    TradeTypes.Limits limits = types.forChoice(symbol, chosen, at, readFrame, readAtr);
    Evaluation evaluation =
        evaluator.evaluateAiPlan(
            judgement,
            entry,
            limits.atr(),
            instrument,
            limits.profile(),
            aiLed.minFirstTarget(symbol, limits.profile()));
    return typed(evaluation, symbol, limits, at);
  }

  /**
   * Finishes a code candidate the AI agreed with but gave no plan of its own for (ADR-0118): it
   * follows the instrument's style, so it gets that type's chart and the same top-down scalp check
   * as the AI's own plans. On a market that does not take that type, code's plan is not traded: its
   * stop and targets are still a scalp's, whatever it is called (ADR-0193).
   *
   * @param evaluation the candidate after its code rules
   * @param symbol instrument
   * @param at the moment of the entry
   * @param readFrame the candle size read
   * @param readAtr that size's average candle range
   * @return the plan with its trade type, or why it was rejected
   */
  public Evaluation finishCodePlan(
      Evaluation evaluation, String symbol, Instant at, Timeframe readFrame, double readAtr) {
    if (evaluation instanceof Evaluation.Accepted) {
      Optional<String> closed = types.codePlanClosed(symbol);
      if (closed.isPresent()) {
        log.info("{} code plan not traded: {}", symbol, closed.get());
        return new Evaluation.Rejected(SkipReason.LOW_REWARD_TO_RISK, closed.get());
      }
    }
    return typed(evaluation, symbol, types.forChoice(symbol, null, at, readFrame, readAtr), at);
  }

  /** Applies the scalp check and stores the trade type on an accepted plan. */
  private Evaluation typed(
      Evaluation evaluation, String symbol, TradeTypes.Limits limits, Instant at) {
    if (!(evaluation instanceof Evaluation.Accepted a)) {
      return evaluation;
    }
    if (limits.style() == TradingStyle.SCALP && frames != null) {
      var against = frames.scalpAgainst(symbol, at, a.signal().direction());
      if (against.isPresent()) {
        return new Evaluation.Rejected(SkipReason.COUNTER_TREND, against.get());
      }
    }
    log.info(
        "{} plan accepted as {} on {} candles (normal range {} points)",
        symbol,
        limits.style(),
        limits.timeframe().code(),
        limits.horizon().atr().stripTrailingZeros().toPlainString());
    return new Evaluation.Accepted(a.signal().withHorizon(limits.horizon()));
  }

  /**
   * The 5m, 15m and hourly charts' direction as one line for the AI's brief (ADR-0116), so a scalp
   * is read top-down and never from the last 5 minute candle alone.
   *
   * @param symbol instrument
   * @param at the moment of the read
   * @return the line, or an empty string without the check
   */
  public String scalpCharts(String symbol, Instant at) {
    return frames == null || at == null ? "" : "- " + frames.describe(symbol, at);
  }

  /**
   * Whether the AI picks the trade type itself.
   *
   * @return {@code true} when trade types are on
   */
  public boolean enabled() {
    return types.enabled();
  }

  /**
   * The trade types offered to the AI now, for its brief.
   *
   * @param symbol instrument
   * @param at the moment of the read
   * @param readFrame the candle size read
   * @param readAtr that size's average candle range
   * @return the types and their limits
   */
  public List<TradeTypes.Limits> offered(
      String symbol, Instant at, Timeframe readFrame, double readAtr) {
    return types.offered(symbol, at, readFrame, readAtr);
  }
}
