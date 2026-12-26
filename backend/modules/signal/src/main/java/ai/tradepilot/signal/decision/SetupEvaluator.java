package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Applies the code rules to an AI verdict, in order, and stops at the first that fails:
 *
 * <ol>
 *   <li>the AI must see a setup ({@code NO_SETUP});
 *   <li>its conviction must reach the minimum ({@code LOW_CONVICTION});
 *   <li>it must not fight a trending regime ({@code COUNTER_TREND});
 *   <li>enough reward for the risk ({@code LOW_REWARD_TO_RISK}): against a range edge or without a
 *       trend, the room to the nearest swing level must be at least the style's minimum (1.5R for
 *       Intraday). With the trend, the last swing high (for a long) is expected to break, so it
 *       only needs room for the first target (1R); with point targets the target itself must still
 *       pay the style's minimum (ADR-0029);
 *   <li>at least one contract must fit the risk budget ({@code SIZE_TOO_SMALL}).
 * </ol>
 *
 * <p>The trader's trading style (ADR-0029) sets the conviction, reward-to-risk and stop rules and,
 * for Scalp, point targets; risk and sizing never depend on the style.
 *
 * <p>A strategy adopted from the strategy lab (ADR-0031) has its own rules, checked by {@link
 * #evaluateAdopted}: the stop and target are the strategy's fixed points, and the swing-level and
 * trend rules do not apply, because the strategy was tested without them.
 *
 * <p>A price action candidate (ADR-0035) brings its own stop and next level from the chart; {@link
 * #evaluatePriceAction} checks them against the style's limits.
 *
 * <p>Pure logic with no I/O, so every rule is unit-tested and the same code runs in backtests.
 */
@Component
public class SetupEvaluator {

  private static final Logger log = LoggerFactory.getLogger(SetupEvaluator.class);

  /**
   * A level closer than the first target still allows a trade when it is at least this share of it
   * away (ADR-0035): the first target then moves to the level, so the trade takes the points the
   * chart offers instead of waiting for a perfect one.
   */
  public static final double MIN_FIRST_TARGET_SHARE = 0.6;

  private final SignalSettings settings;
  private final LevelCalculator levels;
  private final PositionSizer sizer;
  private final TargetFloor floor;
  private final StopPlacement stops;
  private StopFloor stopFloor = StopFloor.NONE;

  /**
   * Without a cost floor on the first target; used by backtests and tests.
   *
   * @param settings signal rules
   * @param levels level calculator
   * @param sizer position sizer
   */
  public SetupEvaluator(SignalSettings settings, LevelCalculator levels, PositionSizer sizer) {
    this(settings, levels, sizer, TargetFloor.NONE, StopPlacement.NONE);
  }

  /**
   * Without stop placement; used by tests.
   *
   * @param settings signal rules
   * @param levels level calculator
   * @param sizer position sizer
   * @param floor smallest first target per instrument (ADR-0044)
   */
  public SetupEvaluator(
      SignalSettings settings, LevelCalculator levels, PositionSizer sizer, TargetFloor floor) {
    this(settings, levels, sizer, floor, StopPlacement.NONE);
  }

  /**
   * @param settings signal rules
   * @param levels level calculator
   * @param sizer position sizer
   * @param floor smallest first target per instrument, so every trade clears its costs (ADR-0044)
   * @param stops moves the AI's stops out of stop-hunt zones (ADR-0060)
   */
  @Autowired
  public SetupEvaluator(
      SignalSettings settings,
      LevelCalculator levels,
      PositionSizer sizer,
      TargetFloor floor,
      StopPlacement stops) {
    this.settings = settings;
    this.levels = levels;
    this.sizer = sizer;
    this.floor = floor == null ? TargetFloor.NONE : floor;
    this.stops = stops == null ? StopPlacement.NONE : stops;
  }

  /**
   * Keeps every stop far enough away to survive a normal pullback and to pay its costs (ADR-0118).
   * A setter, because backtests and older tests run without it.
   *
   * @param floor the closest stop allowed per instrument
   */
  @Autowired(required = false)
  public void useStopFloor(StopFloor floor) {
    this.stopFloor = floor == null ? StopFloor.NONE : floor;
  }

  /**
   * Evaluates one verdict.
   *
   * @param judgement the AI verdict
   * @param regime regime label from code
   * @param indicators indicators at the analysed candle
   * @param entry entry price (the candle close)
   * @param instrument contract specification (tick size, contract value)
   * @return the plan or the reason to skip
   */
  public Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument) {
    return evaluate(judgement, regime, indicators, entry, instrument, settings, levels, null);
  }

  /**
   * Evaluates one verdict with a trading style's rules (ADR-0029).
   *
   * @param judgement the AI verdict (or the code candidate, in backtests)
   * @param regime regime label from code
   * @param indicators indicators at the analysed candle
   * @param entry entry price (the candle close)
   * @param instrument contract specification (tick size, contract value)
   * @param style the style's profile
   * @return the plan or the reason to skip
   */
  public Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument,
      StyleProfile style) {
    SignalSettings styled = settings.withStyle(style);
    return evaluate(
        judgement,
        regime,
        indicators,
        entry,
        instrument,
        styled,
        new LevelCalculator(styled),
        style.targetPointsOf(instrument.symbol()));
  }

  /**
   * Evaluates one verdict with this evaluator's own rules and point targets; used by backtests,
   * whose strategy already carries the style's rules.
   *
   * @param judgement the verdict
   * @param regime regime label from code
   * @param indicators indicators at the analysed candle
   * @param entry entry price
   * @param instrument contract specification
   * @param targetPoints first target in price points, or {@code null} for R targets
   * @return the plan or the reason to skip
   */
  public Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument,
      BigDecimal targetPoints) {
    return evaluate(
        judgement, regime, indicators, entry, instrument, settings, levels, targetPoints);
  }

  /**
   * Evaluates a verdict on a signal of an adopted strategy (ADR-0031), in order:
   *
   * <ol>
   *   <li>the AI must agree there is a trade ({@code NO_SETUP}) in the strategy's direction ({@code
   *       NO_SETUP} with the disagreement);
   *   <li>its conviction must reach the style's minimum ({@code LOW_CONVICTION});
   *   <li>at least one contract must fit the risk budget ({@code SIZE_TOO_SMALL}).
   * </ol>
   *
   * <p>The stop and target sit the strategy's points from the entry; all three targets are the
   * strategy's target, so the take-profit on the exchange closes the whole trade there, as in the
   * test.
   *
   * @param judgement the AI verdict (or the candidate as if the AI agreed, before asking it)
   * @param signalled direction the strategy's entry rule fired in
   * @param entry entry price (the candle close)
   * @param instrument contract specification
   * @param style the trading style's profile (minimum conviction)
   * @param strategy the adopted strategy
   * @return the plan, carrying the strategy's exit rules, or the reason to skip
   */
  public Evaluation evaluateAdopted(
      SetupJudgement judgement,
      Direction signalled,
      BigDecimal entry,
      Instrument instrument,
      StyleProfile style,
      AdoptedStrategy strategy) {
    Optional<Evaluation.Rejected> veto = veto(judgement, signalled, style);
    if (veto.isPresent()) {
      return veto.get();
    }
    TradeLevels plan = fixedLevels(signalled, entry, instrument.tickSize(), strategy);
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            entry,
            plan.stop(),
            contractValue,
            settings.referenceEquity(),
            settings.riskPct(),
            settings.maxLeverage());
    if (size.contracts() == 0) {
      return new Evaluation.Rejected(
          SkipReason.SIZE_TOO_SMALL,
          "One contract risks more than %s%% of %s"
              .formatted(
                  settings.riskPct().toPlainString(), settings.referenceEquity().toPlainString()));
    }
    return new Evaluation.Accepted(
        new TradeSignal(
                signalled,
                setupTypeOf(strategy.family()),
                judgement.conviction(),
                plan,
                size,
                settings.referenceEquity(),
                SignalTracking.created(),
                null)
            .withStrategy(
                new StrategyPlan(
                    strategy.id(),
                    strategy.candidateId(),
                    strategy.breakEvenAtR(),
                    strategy.timeStopBars())));
  }

  /**
   * Evaluates a verdict on a price action candidate (ADR-0035) with a trading style's rules.
   *
   * @param judgement the AI verdict (or the candidate as if the AI agreed)
   * @param idea the candidate, carrying the price action setup
   * @param entry entry price (the candle close)
   * @param atr average candle range at the close
   * @param instrument contract specification
   * @param style the style's profile
   * @return the plan or the reason to skip
   * @see #evaluatePriceAction(SetupJudgement, DetectedSetup, BigDecimal, double, Instrument,
   *     BigDecimal)
   */
  public Evaluation evaluatePriceAction(
      SetupJudgement judgement,
      DetectedSetup idea,
      BigDecimal entry,
      double atr,
      Instrument instrument,
      StyleProfile style) {
    return priceAction(
        judgement,
        idea,
        entry,
        atr,
        instrument,
        settings.withStyle(style),
        style.targetPointsOf(instrument.symbol()));
  }

  /**
   * Evaluates a verdict on a price action candidate (ADR-0035), in order:
   *
   * <ol>
   *   <li>the AI must agree there is a trade ({@code NO_SETUP}) in the setup's direction;
   *   <li>its conviction must reach the minimum ({@code LOW_CONVICTION});
   *   <li>the stop is the chart's own (beyond the sweep wick, the retested level, the pullback),
   *       widened to the style's noise floor; further than the style's widest stop is too much risk
   *       ({@code LOW_REWARD_TO_RISK});
   *   <li>the next key level must leave room for the first target; a level closer than that but
   *       still at least {@link #MIN_FIRST_TARGET_SHARE} of it becomes the first target (the points
   *       the chart surely offers), and the final target (that level, capped at the larger of twice
   *       the first target and the style's largest reward-to-risk; the cap itself on open ground)
   *       must pay the style's minimum reward ({@code LOW_REWARD_TO_RISK});
   *   <li>at least one contract must fit the risk budget ({@code SIZE_TOO_SMALL}).
   * </ol>
   *
   * <p>There is no counter-trend rule: a sweep or a structure turn trades against the recent move
   * by design, and the bigger trend is checked separately ({@code EntryFilters}).
   *
   * @param judgement the verdict
   * @param idea the candidate, carrying the price action setup
   * @param entry entry price
   * @param atr average candle range at the close
   * @param instrument contract specification
   * @param targetPoints first target in price points, or {@code null} for a 1R first target
   * @return the plan or the reason to skip
   */
  public Evaluation evaluatePriceAction(
      SetupJudgement judgement,
      DetectedSetup idea,
      BigDecimal entry,
      double atr,
      Instrument instrument,
      BigDecimal targetPoints) {
    return priceAction(judgement, idea, entry, atr, instrument, settings, targetPoints);
  }

  /** Applies the price action rules with the given settings. */
  private Evaluation priceAction(
      SetupJudgement judgement,
      DetectedSetup idea,
      BigDecimal entry,
      double atr,
      Instrument instrument,
      SignalSettings s,
      BigDecimal targetPoints) {
    PriceActionSetup setup = Objects.requireNonNull(idea.priceAction(), "priceAction");
    if (!judgement.trade()) {
      return new Evaluation.Rejected(SkipReason.NO_SETUP, judgement.reasoning());
    }
    Direction direction = idea.direction();
    if (judgement.direction() != direction) {
      return new Evaluation.Rejected(
          SkipReason.NO_SETUP,
          "The chart shows a %s but the AI sees %s: %s"
              .formatted(direction, judgement.direction(), judgement.reasoning()));
    }
    if (judgement.conviction() < s.minConviction()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_CONVICTION,
          "Conviction %d is below the minimum of %d"
              .formatted(judgement.conviction(), s.minConviction()));
    }
    BigDecimal tick = instrument.tickSize();
    BigDecimal sign = BigDecimal.valueOf(direction.sign());
    double close = entry.doubleValue();
    double risk = Math.abs(close - setup.stop());
    double floor = s.minStopAtr().doubleValue() * atr;
    double minStop = stopRoom(instrument, entry);
    double widest = Math.max(s.maxStopAtr().doubleValue() * atr, minStop);
    risk = Math.max(risk, Math.max(floor, minStop));
    if (risk > widest) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "The chart's stop is %s points away, more than the %s points this style allows"
              .formatted(points(risk), points(widest)));
    }
    double first =
        targetPoints != null && targetPoints.signum() > 0 ? targetPoints.doubleValue() : risk;
    double room = setup.target() > 0 ? Math.abs(setup.target() - close) : Double.NaN;
    if (!Double.isNaN(room) && room < first) {
      if (room < MIN_FIRST_TARGET_SHARE * first) {
        return new Evaluation.Rejected(
            SkipReason.LOW_REWARD_TO_RISK,
            "The next level %s is only %s points away, less than %s of the %s-point first target"
                .formatted(
                    points(setup.target()),
                    points(room),
                    points(MIN_FIRST_TARGET_SHARE * first),
                    points(first)));
      }
      // Take the sure points: the first target is the level in the way.
      first = room;
    }
    double cap = Math.max(2 * first, s.maxRewardToRisk().doubleValue() * risk);
    double finalDistance = Double.isNaN(room) ? cap : Math.min(room, cap);
    double reward = finalDistance / risk;
    if (reward < s.minRewardToRisk().doubleValue()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "Reward %s points for %s points of risk (%.2fR) is below %s"
              .formatted(
                  points(finalDistance),
                  points(risk),
                  reward,
                  s.minRewardToRisk().toPlainString()));
    }
    BigDecimal stop = at(entry, -risk, sign, tick);
    BigDecimal target1 = at(entry, first, sign, tick);
    BigDecimal target3 = at(entry, finalDistance, sign, tick);
    BigDecimal target2 = at(entry, (first + finalDistance) / 2, sign, tick);
    BigDecimal riskPerUnit = entry.subtract(stop).abs();
    TradeLevels plan =
        new TradeLevels(
            entry,
            stop,
            target1,
            target2,
            target3,
            riskPerUnit,
            target3.subtract(entry).abs().divide(riskPerUnit, 2, RoundingMode.HALF_UP),
            setup.target() > 0 ? BigDecimal.valueOf(setup.target()) : null);
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            entry, plan.stop(), contractValue, s.referenceEquity(), s.riskPct(), s.maxLeverage());
    if (size.contracts() == 0) {
      return new Evaluation.Rejected(
          SkipReason.SIZE_TOO_SMALL,
          "One contract risks more than %s%% of %s"
              .formatted(s.riskPct().toPlainString(), s.referenceEquity().toPlainString()));
    }
    return floored(
        instrument,
        new Evaluation.Accepted(
            new TradeSignal(
                direction,
                idea.setupType(),
                judgement.conviction(),
                plan,
                size,
                s.referenceEquity(),
                SignalTracking.created(),
                null)));
  }

  /**
   * Checks the AI's own plan (ADR-0037) when it read the market itself, in order:
   *
   * <ol>
   *   <li>the AI must want a trade ({@code NO_SETUP}) and give a stop and a first target ({@code
   *       NO_SETUP});
   *   <li>its conviction must reach the style's minimum ({@code LOW_CONVICTION});
   *   <li>the stop must be on the losing side; closer than the style's noise floor or the stop
   *       floor (ADR-0118) it is widened to it, further than the style's widest stop is too much
   *       risk ({@code LOW_REWARD_TO_RISK});
   *   <li>the targets must be on the winning side; TP1 must reach {@code minFirstTarget} points
   *       ({@code LOW_REWARD_TO_RISK}); a missing or out-of-order TP2 or TP3 is filled in from the
   *       others;
   *   <li>the final target must pay the style's minimum reward-to-risk ({@code
   *       LOW_REWARD_TO_RISK});
   *   <li>the stop is moved out of stop-hunt zones (ADR-0060) when the moved stop still passes the
   *       two rules above;
   *   <li>at least one contract must fit the risk budget ({@code SIZE_TOO_SMALL}).
   * </ol>
   *
   * <p>There is no regime or counter-trend rule: the AI read the whole picture, and the discipline
   * layer still guards every entry.
   *
   * @param judgement the AI's verdict with its own prices
   * @param entry entry price (the candle close)
   * @param atr average candle range at the close
   * @param instrument contract specification
   * @param style the style's profile
   * @param minFirstTarget smallest first target in points, or {@code null} for none
   * @return the plan or the reason to skip
   */
  public Evaluation evaluateAiPlan(
      SetupJudgement judgement,
      BigDecimal entry,
      double atr,
      Instrument instrument,
      StyleProfile style,
      BigDecimal minFirstTarget) {
    SignalSettings s = settings.withStyle(style);
    if (!judgement.trade()) {
      return new Evaluation.Rejected(SkipReason.NO_SETUP, judgement.reasoning());
    }
    AiTradePlan own = judgement.plan();
    if (own == null) {
      return new Evaluation.Rejected(
          SkipReason.NO_SETUP, "The AI wanted to trade but gave no stop or first target");
    }
    if (judgement.conviction() < s.minConviction()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_CONVICTION,
          "Conviction %d is below the minimum of %d"
              .formatted(judgement.conviction(), s.minConviction()));
    }
    Direction direction = judgement.direction();
    int sign = direction.sign();
    double close = entry.doubleValue();
    double risk = (close - own.stop()) * sign;
    if (risk <= 0) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "The AI's stop %s is on the wrong side of the entry %s for a %s"
              .formatted(points(own.stop()), points(close), direction));
    }
    double floor = s.minStopAtr().doubleValue() * atr;
    double minStop = stopRoom(instrument, entry);
    double widest = Math.max(s.maxStopAtr().doubleValue() * atr, minStop);
    risk = Math.max(risk, Math.max(floor, minStop));
    if (risk > widest) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "The AI's stop is %s points away, more than the %s points this style allows"
              .formatted(points(risk), points(widest)));
    }
    double first = (own.target1() - close) * sign;
    if (first <= 0) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "The AI's first target %s is on the wrong side of the entry %s for a %s"
              .formatted(points(own.target1()), points(close), direction));
    }
    if (minFirstTarget != null && first < minFirstTarget.doubleValue()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "The AI's first target is only %s points away; at least %s points are needed to beat the"
                  .formatted(points(first), minFirstTarget.toPlainString())
              + " costs");
    }
    double last = own.target3() > 0 ? (own.target3() - close) * sign : 0;
    double middle = own.target2() > 0 ? (own.target2() - close) * sign : 0;
    if (middle < first) {
      middle = 0;
    }
    last = Math.max(last, Math.max(middle, first));
    if (middle == 0) {
      middle = (first + last) / 2;
    }
    middle = Math.min(middle, last);
    double reward = last / risk;
    if (reward < s.minRewardToRisk().doubleValue()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_REWARD_TO_RISK,
          "The AI's final target pays %s points for %s points of risk (%.2fR), below %s"
              .formatted(points(last), points(risk), reward, s.minRewardToRisk().toPlainString()));
    }
    risk = guarded(instrument, direction, entry, risk, atr, widest, last, s);
    BigDecimal tick = instrument.tickSize();
    BigDecimal sign1 = BigDecimal.valueOf(sign);
    BigDecimal stop = at(entry, -risk, sign1, tick);
    BigDecimal target1 = at(entry, first, sign1, tick);
    BigDecimal target2 = at(entry, middle, sign1, tick);
    BigDecimal target3 = at(entry, last, sign1, tick);
    BigDecimal riskPerUnit = entry.subtract(stop).abs();
    TradeLevels plan =
        new TradeLevels(
            entry,
            stop,
            target1,
            target2,
            target3,
            riskPerUnit,
            target3.subtract(entry).abs().divide(riskPerUnit, 2, RoundingMode.HALF_UP),
            null);
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            entry, plan.stop(), contractValue, s.referenceEquity(), s.riskPct(), s.maxLeverage());
    if (size.contracts() == 0) {
      return new Evaluation.Rejected(
          SkipReason.SIZE_TOO_SMALL,
          "One contract risks more than %s%% of %s"
              .formatted(s.riskPct().toPlainString(), s.referenceEquity().toPlainString()));
    }
    return floored(
        instrument,
        new Evaluation.Accepted(
            new TradeSignal(
                direction,
                judgement.setupType(),
                judgement.conviction(),
                plan,
                size,
                s.referenceEquity(),
                SignalTracking.created(),
                null)));
  }

  /**
   * The stop distance after the stop-hunt guard (ADR-0060). A moved stop is used only while it
   * stays within the style's widest stop, the final target still pays the minimum reward-to-risk
   * and at least one contract still fits the risk budget; otherwise the planned stop stays, so the
   * guard never turns a trade away.
   */
  private double guarded(
      Instrument instrument,
      Direction direction,
      BigDecimal entry,
      double risk,
      double atr,
      double widest,
      double last,
      SignalSettings s) {
    int sign = direction.sign();
    String symbol = instrument.symbol();
    double close = entry.doubleValue();
    StopPlacement.Placed placed = stops.place(symbol, direction, close, close - risk * sign, atr);
    if (!placed.moved()) {
      return risk;
    }
    double moved = (close - placed.stop()) * sign;
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    boolean fits =
        sizer
                .size(
                    entry,
                    BigDecimal.valueOf(placed.stop()),
                    contractValue,
                    s.referenceEquity(),
                    s.riskPct(),
                    s.maxLeverage())
                .contracts()
            > 0;
    if (moved > widest || last / moved < s.minRewardToRisk().doubleValue() || !fits) {
      log.info(
          "Stop guard for {} not used: a stop {} points away would be too wide, pay too little"
              + " or not fit one contract",
          symbol,
          points(moved));
      return risk;
    }
    return Math.max(risk, moved);
  }

  /** The closest stop pullbacks and costs allow (ADR-0118), in points; zero without a floor. */
  private double stopRoom(Instrument instrument, BigDecimal entry) {
    BigDecimal floor = stopFloor.minStopPoints(instrument.symbol(), entry);
    return floor == null ? 0 : floor.doubleValue();
  }

  /** A price a distance from the entry in the trade's direction, rounded to the tick. */
  private static BigDecimal at(
      BigDecimal entry, double distance, BigDecimal sign, BigDecimal tick) {
    return LevelCalculator.roundToTick(
        entry.add(BigDecimal.valueOf(distance).multiply(sign)), tick, RoundingMode.HALF_UP);
  }

  /**
   * Applies the cost floor (ADR-0044) to an accepted plan: a first target closer than the floor is
   * moved out to it when the final target lies beyond the floor (the second target moves along when
   * needed); a plan whose final target does not even reach the floor is rejected ({@code
   * TARGET_BELOW_COSTS}), because it cannot pay its costs. Adopted strategies are not floored: they
   * exit exactly as they were tested.
   */
  private Evaluation floored(Instrument instrument, Evaluation evaluation) {
    if (!(evaluation instanceof Evaluation.Accepted accepted)) {
      return evaluation;
    }
    BigDecimal min = floor.firstTargetFloor(instrument.symbol());
    if (min == null || min.signum() <= 0) {
      return evaluation;
    }
    return withFloor(
        accepted.signal(), min, floor.costPoints(instrument.symbol()), instrument.tickSize());
  }

  /**
   * The cost floor on one plan (pure, for tests).
   *
   * @param signal the accepted plan
   * @param min smallest first target distance in points
   * @param cost round-trip costs in points, for the message, or {@code null}
   * @param tick price increment
   * @return the plan, with the first target moved out if needed, or the rejection
   */
  static Evaluation withFloor(
      TradeSignal signal, BigDecimal min, BigDecimal cost, BigDecimal tick) {
    TradeLevels l = signal.levels();
    BigDecimal sign = BigDecimal.valueOf(signal.direction().sign());
    BigDecimal first = l.target1().subtract(l.entry()).multiply(sign);
    if (first.compareTo(min) >= 0) {
      return new Evaluation.Accepted(signal);
    }
    BigDecimal last = l.target3().subtract(l.entry()).multiply(sign);
    String costs =
        cost == null ? "" : " (trading costs are about %s points)".formatted(plain(cost));
    if (last.compareTo(min) < 0) {
      return new Evaluation.Rejected(
          SkipReason.TARGET_BELOW_COSTS,
          "The furthest target is only %s points away; a trade needs at least %s%s"
              .formatted(plain(last), plain(min), costs));
    }
    RoundingMode away = signal.direction().sign() > 0 ? RoundingMode.CEILING : RoundingMode.FLOOR;
    BigDecimal target1 = onTick(l.entry().add(min.multiply(sign)), tick, away);
    if (target1.subtract(l.target3()).multiply(sign).signum() > 0) {
      target1 = l.target3();
    }
    BigDecimal target2 = l.target2();
    if (target2.subtract(target1).multiply(sign).signum() < 0) {
      target2 =
          onTick(
              target1.add(l.target3()).divide(BigDecimal.TWO, 12, RoundingMode.HALF_UP),
              tick,
              away);
    }
    log.info(
        "First target moved from {} to {} so it clears the costs ({} points minimum{})",
        l.target1(),
        target1,
        plain(min),
        costs);
    TradeLevels moved =
        new TradeLevels(
            l.entry(),
            l.stop(),
            target1,
            target2,
            l.target3(),
            l.riskPerUnit(),
            l.rewardToRisk(),
            l.opposingLevel());
    return new Evaluation.Accepted(signal.withLevels(moved));
  }

  /** Rounds to the tick, or leaves the price as it is without one. */
  private static BigDecimal onTick(BigDecimal price, BigDecimal tick, RoundingMode mode) {
    return tick == null || tick.signum() <= 0
        ? price
        : LevelCalculator.roundToTick(price, tick, mode);
  }

  /** A decimal as plain text. */
  private static String plain(BigDecimal value) {
    return value.stripTrailingZeros().toPlainString();
  }

  /** A distance or price as plain text with at most two decimals. */
  private static String points(double value) {
    return BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }

  /**
   * Whether the AI turns a strategy's signal down.
   *
   * @param judgement the AI's verdict
   * @param signalled the strategy's direction
   * @param style the style, for its minimum conviction
   * @return why, or empty when it agrees
   */
  public static Optional<Evaluation.Rejected> veto(
      SetupJudgement judgement, Direction signalled, StyleProfile style) {
    if (!judgement.trade()) {
      return Optional.of(new Evaluation.Rejected(SkipReason.NO_SETUP, judgement.reasoning()));
    }
    if (judgement.direction() != signalled) {
      return Optional.of(
          new Evaluation.Rejected(
              SkipReason.NO_SETUP,
              "The strategy signals %s but the AI sees %s: %s"
                  .formatted(signalled, judgement.direction(), judgement.reasoning())));
    }
    if (judgement.conviction() < style.minConviction()) {
      return Optional.of(
          new Evaluation.Rejected(
              SkipReason.LOW_CONVICTION,
              "Conviction %d is below the minimum of %d"
                  .formatted(judgement.conviction(), style.minConviction())));
    }
    return Optional.empty();
  }

  /**
   * The strategy's fixed stop and target, rounded to the tick. Every target is the strategy's
   * target, so the bracket's take-profit closes the whole trade there.
   *
   * @param direction long or short
   * @param entry entry price
   * @param tickSize price increment
   * @param strategy the adopted strategy
   * @return the levels
   */
  public static TradeLevels fixedLevels(
      Direction direction, BigDecimal entry, BigDecimal tickSize, AdoptedStrategy strategy) {
    BigDecimal sign = BigDecimal.valueOf(direction.sign());
    BigDecimal stop =
        LevelCalculator.roundToTick(
            entry.subtract(strategy.stopPoints().multiply(sign)), tickSize, RoundingMode.HALF_UP);
    BigDecimal target =
        LevelCalculator.roundToTick(
            entry.add(strategy.targetPoints().multiply(sign)), tickSize, RoundingMode.HALF_UP);
    BigDecimal risk = entry.subtract(stop).abs();
    BigDecimal reward = target.subtract(entry).abs();
    return new TradeLevels(
        entry,
        stop,
        target,
        target,
        target,
        risk,
        reward.divide(risk, 2, RoundingMode.HALF_UP),
        null);
  }

  /**
   * The setup type a strategy family is shown and stored as.
   *
   * @param family setup family
   * @return the closest setup type
   */
  public static SetupType setupTypeOf(SetupFamily family) {
    return switch (family) {
      case TREND_PULLBACK -> SetupType.TREND_PULLBACK;
      case BREAKOUT -> SetupType.BREAKOUT;
      case EMA_CROSS -> SetupType.MOMENTUM_CONTINUATION;
      case MEAN_REVERSION -> SetupType.RANGE_REVERSAL;
      case SWEEP_RECLAIM -> SetupType.LIQUIDITY_SWEEP;
      case TREND_DIP -> SetupType.TREND_PULLBACK;
    };
  }

  /** Applies the rules in order with the given settings. */
  private Evaluation evaluate(
      SetupJudgement judgement,
      MarketRegime regime,
      IndicatorSnapshot indicators,
      BigDecimal entry,
      Instrument instrument,
      SignalSettings settings,
      LevelCalculator levels,
      BigDecimal targetPoints) {
    if (!judgement.trade()) {
      return new Evaluation.Rejected(SkipReason.NO_SETUP, judgement.reasoning());
    }
    if (judgement.conviction() < settings.minConviction()) {
      return new Evaluation.Rejected(
          SkipReason.LOW_CONVICTION,
          "Conviction %d is below the minimum of %d"
              .formatted(judgement.conviction(), settings.minConviction()));
    }
    Direction direction = judgement.direction();
    if ((regime == MarketRegime.TRENDING_UP && direction == Direction.SHORT)
        || (regime == MarketRegime.TRENDING_DOWN && direction == Direction.LONG)) {
      return new Evaluation.Rejected(
          SkipReason.COUNTER_TREND, "%s against a %s market".formatted(direction, regime));
    }
    TradeLevels plan =
        levels.calculate(
            direction,
            entry,
            indicators,
            instrument.tickSize(),
            targetPoints,
            stopRoom(instrument, entry));
    boolean withTrend =
        (regime == MarketRegime.TRENDING_UP && direction == Direction.LONG)
            || (regime == MarketRegime.TRENDING_DOWN && direction == Direction.SHORT);
    Optional<String> lowReward = lowReward(plan, withTrend, targetPoints, settings);
    if (lowReward.isPresent()) {
      return new Evaluation.Rejected(SkipReason.LOW_REWARD_TO_RISK, lowReward.get());
    }
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            entry,
            plan.stop(),
            contractValue,
            settings.referenceEquity(),
            settings.riskPct(),
            settings.maxLeverage());
    if (size.contracts() == 0) {
      return new Evaluation.Rejected(
          SkipReason.SIZE_TOO_SMALL,
          "One contract risks more than %s%% of %s"
              .formatted(
                  settings.riskPct().toPlainString(), settings.referenceEquity().toPlainString()));
    }
    return floored(
        instrument,
        new Evaluation.Accepted(
            new TradeSignal(
                direction,
                judgement.setupType(),
                judgement.conviction(),
                plan,
                size,
                settings.referenceEquity(),
                SignalTracking.created(),
                null)));
  }

  /**
   * Checks the reward rule; see the class comment.
   *
   * @return why the reward is too low, or empty
   */
  private static Optional<String> lowReward(
      TradeLevels plan, boolean withTrend, BigDecimal targetPoints, SignalSettings settings) {
    BigDecimal min = settings.minRewardToRisk();
    if (!withTrend) {
      return plan.rewardToRisk().compareTo(min) < 0
          ? Optional.of(
              "Reward-to-risk %s to the nearest swing level %s is below %s"
                  .formatted(
                      plan.rewardToRisk().toPlainString(),
                      plan.opposingLevel() == null ? "-" : plan.opposingLevel().toPlainString(),
                      min.toPlainString()))
          : Optional.empty();
    }
    BigDecimal risk = plan.riskPerUnit();
    if (targetPoints != null && targetPoints.signum() > 0) {
      BigDecimal targetR = targetPoints.divide(risk, 2, RoundingMode.DOWN);
      if (targetR.compareTo(min) < 0) {
        return Optional.of(
            "The %s-point target pays only %sR: the stop behind the last swing needs %s points"
                .formatted(
                    targetPoints.stripTrailingZeros().toPlainString(),
                    targetR.toPlainString(),
                    risk.stripTrailingZeros().toPlainString()));
      }
    }
    if (plan.opposingLevel() != null) {
      BigDecimal room = plan.opposingLevel().subtract(plan.entry()).abs();
      BigDecimal firstTarget = plan.target1().subtract(plan.entry()).abs();
      if (room.compareTo(firstTarget) < 0) {
        return Optional.of(
            "The swing level %s comes before the first target %s"
                .formatted(plan.opposingLevel().toPlainString(), plan.target1().toPlainString()));
      }
    }
    return Optional.empty();
  }
}
