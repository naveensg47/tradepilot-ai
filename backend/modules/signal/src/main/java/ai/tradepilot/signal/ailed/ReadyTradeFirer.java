package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.checklist.Checklist;
import ai.tradepilot.signal.checklist.ChecklistInputs;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradingStyleService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Turns a ready trade whose trigger traded into a decision (ADR-0039): the AI's prices are checked
 * again at the live price with the same rules as its own read ({@link
 * SetupEvaluator#evaluateAiPlan}), scored on the checklist, stored and published, so the pre-trade
 * check, the discipline layer and the order placer treat it like any other signal.
 *
 * <p>A trade that waited for its price gets one quick second look by the AI after the code checks
 * and before the entry (ADR-0134, {@link EntrySecondLook}): the market may have changed since the
 * plan. A re-entry (ADR-0060) is not looked at again, code decided it on a candle that just closed.
 */
@Component
public class ReadyTradeFirer {

  private static final Logger log = LoggerFactory.getLogger(ReadyTradeFirer.class);
  private static final DateTimeFormatter HHMM =
      DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final DecisionRepository decisions;
  private final ReadyTradeRepository readyTrades;
  private final SetupEvaluator evaluator;
  private final ChecklistScorer checklist;
  private final TradingStyleService styles;
  private final InstrumentCatalog instruments;
  private final MarketHours marketHours;
  private final AiLedRead aiLed;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** The buyers vs sellers check (ADR-0079); off until Spring wires the real one. */
  private OrderFlowCheck flow = OrderFlowCheck.off();

  /** The AI's choice of scalp, intraday or swing (ADR-0114); {@code null} until Spring wires it. */
  private TypedPlanCheck typedPlans;

  /** The AI's second look before entering (ADR-0134); {@code null} until Spring wires it. */
  private EntrySecondLook secondLook;

  /**
   * @param decisions decision store
   * @param readyTrades stored ready trades
   * @param evaluator code rules for the AI's prices
   * @param checklist pre-trade checklist scorer
   * @param styles each instrument's trading style
   * @param instruments contract specifications
   * @param marketHours weekly market closures
   * @param aiLed limits of the AI's own trades
   * @param events event publisher
   * @param clock time source
   */
  public ReadyTradeFirer(
      DecisionRepository decisions,
      ReadyTradeRepository readyTrades,
      SetupEvaluator evaluator,
      ChecklistScorer checklist,
      TradingStyleService styles,
      InstrumentCatalog instruments,
      MarketHours marketHours,
      AiLedRead aiLed,
      ApplicationEventPublisher events,
      Clock clock) {
    this.decisions = decisions;
    this.readyTrades = readyTrades;
    this.evaluator = evaluator;
    this.checklist = checklist;
    this.styles = styles;
    this.instruments = instruments;
    this.marketHours = marketHours;
    this.aiLed = aiLed;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Wires the buyers vs sellers check (ADR-0079): a ready trade whose trigger traded still waits
   * while the other side clearly controls the market. A setter, because the check is optional.
   *
   * @param flow the check
   */
  @Autowired(required = false)
  public void useOrderFlow(OrderFlowCheck flow) {
    this.flow = flow == null ? OrderFlowCheck.off() : flow;
  }

  /**
   * Checks each fired trade against the limits of the trade type the AI gave it (ADR-0114).
   *
   * @param check the typed plan check
   */
  @Autowired(required = false)
  public void useTradeTypes(TypedPlanCheck check) {
    this.typedPlans = check;
  }

  /**
   * Wires the second look before entering (ADR-0134).
   *
   * @param look the look
   */
  @Autowired(required = false)
  public void useSecondLook(EntrySecondLook look) {
    this.secondLook = look;
  }

  /**
   * Fires one ready trade on its own thread, without a second look.
   *
   * @param trade the trade whose trigger traded
   * @param price the live price that reached it
   */
  @Async
  public void fireAsync(ArmedTrade trade, double price) {
    guarded(trade, () -> fire(trade, price));
  }

  /**
   * Fires a ready trade that waited for its price on its own thread, so neither the price feed nor
   * another trade waits for the AI's second look (ADR-0134).
   *
   * @param trade the trade whose trigger traded
   * @param price the live price that reached it
   */
  @Async
  public void fireWithSecondLookAsync(ArmedTrade trade, double price) {
    guarded(trade, () -> fireWithSecondLook(trade, price));
  }

  /** Runs one firing; a failure is noted on the trade, never thrown. */
  private void guarded(ArmedTrade trade, Runnable firing) {
    try {
      firing.run();
    } catch (RuntimeException e) {
      log.error("Ready trade #{} {} could not fire", trade.id(), trade.symbol(), e);
      // R07: the trade was already claimed as fired; say plainly that nothing came of it.
      try {
        readyTrades.markUnacted(
            trade.id(), "Not acted on: checking the trade failed, so no order was sent.");
      } catch (RuntimeException again) {
        log.warn("Ready trade #{}: could not note the failure: {}", trade.id(), again.getMessage());
      }
    }
  }

  /**
   * Fires one ready trade: checks it, stores the decision and publishes it.
   *
   * @param trade the trade whose trigger traded
   * @param price the live price that reached it
   * @return the stored decision, or empty when its read is gone
   */
  public Optional<Decision> fire(ArmedTrade trade, double price) {
    return fire(trade, price, null);
  }

  /**
   * Fires one ready trade like {@link #fire(ArmedTrade, double)}, with the AI's second look between
   * the code checks and the entry (ADR-0134).
   *
   * @param trade the trade whose trigger traded
   * @param price the live price that reached it
   * @return the stored decision, or empty when its read is gone
   */
  public Optional<Decision> fireWithSecondLook(ArmedTrade trade, double price) {
    return fire(trade, price, secondLook);
  }

  /** Fires one ready trade; {@code look} is {@code null} for none. */
  private Optional<Decision> fire(ArmedTrade trade, double price, EntrySecondLook look) {
    Optional<Decision> found = decisions.findById(trade.sourceDecisionId());
    if (found.isEmpty()) {
      log.warn("Ready trade #{}: its read #{} is gone", trade.id(), trade.sourceDecisionId());
      return Optional.empty();
    }
    Decision source = found.get();
    ReadyTrade idea = trade.idea();
    Instant now = clock.instant();
    BigDecimal entry = BigDecimal.valueOf(price);
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            idea.direction(),
            idea.setupType(),
            trade.conviction(),
            "The price reaching %s before the targets".formatted(idea.stop()),
            "Ready trade from the AI's read at %s UTC: %s The price reached the trigger %s."
                .formatted(HHMM.format(trade.createdAt()), idea.reason(), idea.trigger()),
            List.of("Trigger " + idea.trigger() + " reached at " + price),
            (idea.direction() == Direction.LONG ? "Buying: " : "Selling: ") + idea.reason(),
            idea.plan());
    Decision decision = check(trade, source, judgement, entry, now);
    if (look != null && decision.outcome() == DecisionOutcome.SIGNAL) {
      decision = afterLook(trade, source, judgement, decision, look);
    }
    Decision stored = decisions.save(decision);
    readyTrades.linkDecision(trade.id(), stored.id());
    if (stored.outcome() == DecisionOutcome.SIGNAL) {
      TradeSignal s = stored.signal();
      log.info(
          "READY TRADE FIRED #{} -> signal #{} {} {} {}: entry {} stop {} targets {}/{}/{} size {}",
          trade.id(),
          stored.id(),
          stored.symbol(),
          s.direction(),
          s.setupType(),
          s.levels().entry(),
          s.levels().stop(),
          s.levels().target1(),
          s.levels().target2(),
          s.levels().target3(),
          s.size().contracts());
      events.publishEvent(new SignalCreatedEvent(stored));
    } else {
      log.info(
          "Ready trade #{} {} reached its trigger but was skipped: {} ({})",
          trade.id(),
          stored.symbol(),
          stored.skipReason(),
          stored.skipDetail());
    }
    events.publishEvent(new DecisionRecordedEvent(stored));
    return Optional.of(stored);
  }

  /**
   * Takes the second look at a trade that passed the code checks (ADR-0134).
   *
   * <p>The market moved on while the AI looked, so an entry is checked once more at the price now.
   * When that no longer passes, or would chase a move that ran away, the plan at its own price
   * stands and its limit order waits there: the look's delay must not cost a trade. Only a price
   * already past the stop ends it.
   */
  private Decision afterLook(
      ArmedTrade trade,
      Decision source,
      SetupJudgement judgement,
      Decision passed,
      EntrySecondLook look) {
    EntrySecondLook.Look seen = look.look(trade, source, passed.signal(), passed.closePrice());
    Instant now = clock.instant();
    if (seen.skip()) {
      return build(
          source, judgement, passed.closePrice(), now, null, SkipReason.REASON_GONE, seen.note());
    }
    SetupJudgement noted = seen.note() == null ? judgement : withFactor(judgement, seen.note());
    BigDecimal live = seen.priceNow();
    if (live != null && live.compareTo(passed.closePrice()) != 0) {
      if (pastStop(passed.signal(), live)) {
        return build(
            source,
            noted,
            live,
            now,
            null,
            SkipReason.LOW_REWARD_TO_RISK,
            "The price went through the stop %s within seconds of reaching the entry"
                .formatted(passed.signal().levels().stop().toPlainString()));
      }
      if (!trade.chasedBy(live.doubleValue())) {
        Decision again = check(trade, source, noted, live, now);
        if (again.outcome() == DecisionOutcome.SIGNAL) {
          return again;
        }
        log.info(
            "Ready trade #{}: at {} it no longer passes ({}); entering at its own price {}",
            trade.id(),
            live.toPlainString(),
            again.skipDetail(),
            passed.closePrice().toPlainString());
      }
    }
    return build(source, noted, passed.closePrice(), now, passed.signal(), null, null);
  }

  /** Whether the price is at or beyond the plan's stop. */
  private static boolean pastStop(TradeSignal plan, BigDecimal price) {
    return price.subtract(plan.levels().stop()).signum() * plan.direction().sign() <= 0;
  }

  /** The judgement with one more thing that mattered, shown with the decision. */
  private static SetupJudgement withFactor(SetupJudgement j, String factor) {
    List<String> factors = new ArrayList<>(j.keyFactors());
    factors.add(factor);
    return new SetupJudgement(
        j.trade(),
        j.direction(),
        j.setupType(),
        j.conviction(),
        j.invalidation(),
        j.reasoning(),
        factors,
        j.summary(),
        j.plan());
  }

  /** Applies the market hours and the price checks; builds the signal or the skip. */
  private Decision check(
      ArmedTrade trade, Decision source, SetupJudgement judgement, BigDecimal entry, Instant now) {
    Optional<String> closed = marketHours.closedReason(trade.symbol(), now);
    if (closed.isPresent()) {
      return build(source, judgement, entry, now, null, SkipReason.MARKET_CLOSED, closed.get());
    }
    Instrument instrument = instruments.get(trade.symbol());
    StyleProfile profile = styles.profileOf(trade.symbol());
    Evaluation evaluation =
        flow.apply(
            trade.symbol(),
            typedPlans == null
                ? evaluator.evaluateAiPlan(
                    judgement,
                    entry,
                    trade.atr(),
                    instrument,
                    profile,
                    aiLed.minFirstTarget(trade.symbol(), profile))
                : typedPlans.check(
                    judgement, entry, instrument, now, source.timeframe(), trade.atr()));
    return switch (evaluation) {
      case Evaluation.Rejected r ->
          build(source, judgement, entry, now, null, r.reason(), r.detail());
      case Evaluation.Accepted a -> {
        TradeSignal s = a.signal();
        Checklist scored =
            checklist.score(
                new ChecklistInputs(
                    s.direction(),
                    source.regime(),
                    s.levels().rewardToRisk(),
                    s.conviction(),
                    source.indicators(),
                    source.derivatives(),
                    entry,
                    source.closePrice(),
                    null));
        yield build(source, judgement, entry, now, s.withChecklist(scored), null, null);
      }
    };
  }

  /**
   * The decision of a fired ready trade. Its candle key is the moment it fired minus one candle, so
   * the "candle close" the pre-trade check measures freshness from is now; it never falls on a
   * candle boundary, so it can never take the place of a candle's own decision.
   */
  private static Decision build(
      Decision source,
      SetupJudgement judgement,
      BigDecimal entry,
      Instant now,
      TradeSignal signal,
      SkipReason skip,
      String detail) {
    Instant key = now.truncatedTo(ChronoUnit.SECONDS).minus(source.timeframe().duration());
    if (source.timeframe().floor(key).equals(key)) {
      key = key.minusSeconds(1);
    }
    return new Decision(
        null,
        source.symbol(),
        source.timeframe(),
        key,
        now,
        entry,
        source.regime(),
        source.regimeReason(),
        source.indicators(),
        source.derivatives(),
        signal != null ? DecisionOutcome.SIGNAL : DecisionOutcome.SKIPPED,
        skip,
        detail,
        judgement,
        null,
        source.promptVersion(),
        signal,
        source.bigPicture(),
        source.priceAction());
  }
}
