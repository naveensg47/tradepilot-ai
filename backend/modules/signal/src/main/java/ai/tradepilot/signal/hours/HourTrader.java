package ai.tradepilot.signal.hours;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeHorizon;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Trades gold's night return (ADR-0209): five minutes before the world's gold market opens again it
 * sends a trade back toward the price at which that market paused, through the same door as every
 * other trade. The AI is not asked. The two bitcoin rules of {@link HourRule} only practise, in
 * {@link HourPractice}.
 *
 * <p>It runs on the testnet only, risks at most {@link #MAX_RISK_PCT} percent, and switches itself
 * off after losing {@link HourTradeSettings#parkAtR()} times what a trade risks.
 */
@Service
public class HourTrader {

  /** Most a trade may risk, percent of the balance, whatever the trader's own setting. */
  public static final BigDecimal MAX_RISK_PCT = BigDecimal.ONE;

  private static final Logger log = LoggerFactory.getLogger(HourTrader.class);

  /** The rule that places orders. */
  private static final HourRule RULE = HourRule.GOLD_NIGHT_RETURN;

  /** Only gives the signal its lifetime: an order not filled a minute later is cancelled. */
  private static final Timeframe FRAME = Timeframe.M1;

  /** Shown with the trade; the rule has no opinion of its own, so the middle of 1 to 5. */
  private static final int CONVICTION = 3;

  /** How far beyond the price the order may still fill, percent. */
  private static final double ROOM_PCT = 0.02;

  /** Finished days shown for each rule. */
  private static final int SHOWN = 5;

  /** Calendar days that surely hold {@link #SHOWN} trading days. */
  private static final int SHOWN_SPAN = 14;

  private final HourTradeRepository repository;
  private final HourTradeSettings settings;
  private final HourPractice practice;
  private final InstrumentCatalog instruments;
  private final ExchangeGateway exchange;
  private final MarketHours marketHours;
  private final PositionSizer sizer;
  private final SignalSettings signals;
  private final DecisionRepository decisions;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** What the newest check found, for the Trades page. */
  private volatile String note;

  /**
   * @param repository the switch and facts about trades
   * @param settings the limits
   * @param practice what the rules see and would have made
   * @param instruments contract specifications
   * @param exchange tells the testnet from the real exchange
   * @param marketHours when a market's trading pauses
   * @param sizer sizes the plan for the reference equity
   * @param signals risk and reference equity of a plan
   * @param decisions decision store
   * @param events publishes the signal
   * @param clock time source
   */
  public HourTrader(
      HourTradeRepository repository,
      HourTradeSettings settings,
      HourPractice practice,
      InstrumentCatalog instruments,
      ExchangeGateway exchange,
      MarketHours marketHours,
      PositionSizer sizer,
      SignalSettings signals,
      DecisionRepository decisions,
      ApplicationEventPublisher events,
      Clock clock) {
    this.repository = repository;
    this.settings = settings;
    this.practice = practice;
    this.instruments = instruments;
    this.exchange = exchange;
    this.marketHours = marketHours;
    this.sizer = sizer;
    this.signals = signals;
    this.decisions = decisions;
    this.events = events;
    this.clock = clock;
  }

  /**
   * The rules as the Trades page shows them.
   *
   * @param enabled whether the gold rule may place orders
   * @param parkedItself whether it switched itself off because it lost too much
   * @param results results of its closed testnet trades
   * @param note what its newest check found, or {@code null} before the first one
   * @param parkAtR losses, in multiples of a trade's risk, that park it
   * @param reviewAfter practice trades after which a rule's results are worth a decision
   * @param countedFrom first day whose practice trades count
   * @param rules each rule's practice
   */
  public record State(
      boolean enabled,
      boolean parkedItself,
      HourTradeRepository.Results results,
      String note,
      BigDecimal parkAtR,
      int reviewAfter,
      LocalDate countedFrom,
      List<RuleState> rules) {}

  /**
   * One rule's practice.
   *
   * @param rule the rule
   * @param ordersToo whether it also places testnet orders
   * @param next when it looks at its market next
   * @param trades practice trades since the first counted day
   * @param won how many of them made money after costs
   * @param totalPct their results added up, percent of the price
   * @param latest the newest finished days, newest first, also from before the first counted day
   */
  public record RuleState(
      HourRule rule,
      boolean ordersToo,
      Instant next,
      int trades,
      int won,
      double totalPct,
      List<HourPractice.Day> latest) {}

  /**
   * The switch, the results and each rule's practice.
   *
   * @return the state
   */
  public State state() {
    HourTradeRepository.Switch now = current();
    return new State(
        now.enabled(),
        now.parkedItself(),
        repository.resultsSince(Instant.EPOCH),
        note,
        settings.parkAtR(),
        settings.reviewAfter(),
        settings.countedFrom(),
        Arrays.stream(HourRule.values()).map(this::ruleState).toList());
  }

  /**
   * Starts or parks the gold rule's orders; its practice goes on. A running trade keeps its stop,
   * target and time limit. Switching it on again starts counting losses toward parking from zero.
   *
   * @param enabled {@code true} to let new orders start
   */
  public void switchTo(boolean enabled) {
    repository.save(new HourTradeRepository.Switch(enabled, false, clock.instant()));
    log.info("Gold's night return switched {}", enabled ? "on" : "off");
  }

  /**
   * Checks the rule when the candle that ends at its hour closes, on its own thread like the AI's
   * reads. A close seen late (the computer slept) starts nothing, because the chance is over within
   * minutes.
   *
   * @param event the closed candle
   */
  @Async
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle candle = event.candle();
    if (candle.timeframe() != HourPlan.FRAME || !candle.symbol().equals(RULE.symbol())) {
      return;
    }
    LocalDate day = candle.closeTime().atZone(HourRule.ZONE).toLocalDate();
    if (!RULE.tradesOn(day) || !candle.closeTime().equals(RULE.startOn(day).toInstant())) {
      return;
    }
    try {
      note = event.late() ? "The computer was asleep at its moment." : check(candle, day);
    } catch (RuntimeException e) {
      note = "The last check failed; the next one runs on the next trading night.";
      log.error("Gold's night return on {} failed", day, e);
      return;
    }
    log.info("Gold's night return on {}: {}", day, note);
  }

  /** Applies the rule and sends the trade when nothing stands in its way; says what it did. */
  private String check(Candle candle, LocalDate day) {
    if (!running()) {
      return "Switched off.";
    }
    Optional<HourPlan> plan = practice.plan(RULE, day);
    if (plan.isEmpty()) {
      return "A price it needs is missing, so nothing was traded.";
    }
    if (plan.get().direction() == null) {
      return "Gold hardly moved during the pause, so there was nothing to trade.";
    }
    Optional<String> blocker = blocker();
    if (blocker.isPresent()) {
      return "There was a chance, but no trade started: " + blocker.get();
    }
    send(candle, plan.get());
    return "A %s was passed on to the safety checks."
        .formatted(plan.get().direction() == Direction.LONG ? "buy" : "sell");
  }

  /** One rule's practice since the first counted day, and its newest days. */
  private RuleState ruleState(HourRule rule) {
    LocalDate today = clock.instant().atZone(HourRule.ZONE).toLocalDate();
    LocalDate recent = today.minusDays(SHOWN_SPAN);
    LocalDate counted = settings.countedFrom();
    List<HourPractice.Day> days = practice.since(rule, recent.isBefore(counted) ? recent : counted);
    List<Double> results =
        days.stream()
            .filter(d -> !d.day().isBefore(counted) && d.resultPct() != null)
            .map(HourPractice.Day::resultPct)
            .toList();
    return new RuleState(
        rule,
        rule == RULE,
        next(rule, today),
        results.size(),
        (int) results.stream().filter(r -> r > 0).count(),
        results.stream().mapToDouble(Double::doubleValue).sum(),
        days.subList(Math.max(0, days.size() - SHOWN), days.size()).reversed());
  }

  /** When a rule looks at its market next. */
  private Instant next(HourRule rule, LocalDate today) {
    Instant now = clock.instant();
    return today
        .datesUntil(today.plusDays(8))
        .filter(rule::tradesOn)
        .map(day -> rule.startOn(day).toInstant())
        .filter(at -> at.isAfter(now))
        .findFirst()
        .orElseThrow();
  }

  /** The switch as stored, or its start value. */
  private HourTradeRepository.Switch current() {
    return repository
        .findSwitch()
        .orElseGet(() -> new HourTradeRepository.Switch(settings.enabled(), false, Instant.EPOCH));
  }

  /** Whether orders may start; the rule parks itself here once it has lost too much. */
  private boolean running() {
    HourTradeRepository.Switch now = current();
    if (!now.enabled()) {
      return false;
    }
    HourTradeRepository.Results since = repository.resultsSince(now.changedAt());
    if (since.r().compareTo(settings.parkAtR().negate()) > 0) {
      return true;
    }
    repository.save(new HourTradeRepository.Switch(false, true, clock.instant()));
    log.warn(
        "Gold's night return parked itself: {} closed trades lost {} times the risk of one (limit"
            + " {})",
        since.closed(),
        since.r().negate(),
        settings.parkAtR());
    return false;
  }

  /** Why the chance may not become a trade now, or empty. The safety checks come after this. */
  private Optional<String> blocker() {
    if (!exchange.isTestnet()) {
      return Optional.of("it only runs on the testnet account.");
    }
    Optional<String> closed = marketHours.closedReason(RULE.symbol(), clock.instant());
    if (closed.isPresent()) {
      return closed;
    }
    return repository.marketTaken(RULE.symbol())
        ? Optional.of("another gold trade is running.")
        : Optional.empty();
  }

  /** Stores the decision and publishes its signal. */
  private void send(Candle candle, HourPlan plan) {
    Instrument instrument = instruments.get(RULE.symbol());
    TradeLevels levels = levels(plan, candle.close(), instrument.tickSize());
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            levels.entry(),
            levels.stop(),
            contractValue,
            signals.referenceEquity(),
            signals.riskPct().min(MAX_RISK_PCT),
            signals.maxLeverage());
    TradeSignal signal =
        new TradeSignal(
                plan.direction(),
                SetupType.GOLD_NIGHT_RETURN,
                CONVICTION,
                levels,
                size,
                signals.referenceEquity(),
                SignalTracking.created(),
                null)
            .withHorizon(new TradeHorizon(TradingStyle.SCALP, FRAME, null));
    Decision stored = decisions.save(decision(candle, plan, signal));
    log.info(
        "GOLD NIGHT RETURN -> signal #{} {} {}: entry {} stop {} target {}",
        stored.id(),
        stored.symbol(),
        plan.direction(),
        levels.entry(),
        levels.stop(),
        levels.target3());
    events.publishEvent(new SignalCreatedEvent(stored));
    events.publishEvent(new DecisionRecordedEvent(stored));
  }

  /**
   * Entry, stop and target, rounded to the tick. The entry is a little beyond the price so the
   * order fills; stop and target are measured from the price itself, as tested.
   */
  static TradeLevels levels(HourPlan plan, BigDecimal price, BigDecimal tick) {
    int sign = plan.direction().sign();
    BigDecimal entry = away(price, sign * ROOM_PCT, tick);
    BigDecimal stop = away(price, -sign * plan.stopPct(), tick);
    BigDecimal target = away(price, sign * plan.targetPct(), tick);
    BigDecimal risk = entry.subtract(stop).abs();
    return new TradeLevels(
        entry,
        stop,
        target,
        target,
        target,
        risk,
        target.subtract(entry).abs().divide(risk, 2, RoundingMode.HALF_UP),
        null);
  }

  /** A price moved by a percentage of itself, rounded to whole ticks. */
  private static BigDecimal away(BigDecimal price, double pct, BigDecimal tick) {
    return price
        .multiply(BigDecimal.valueOf(1 + pct / 100))
        .divide(tick, 0, RoundingMode.HALF_UP)
        .multiply(tick);
  }

  /**
   * The stored decision. Its candle key is this moment minus one candle and never a candle
   * boundary, as for the other fixed rules, so it cannot take the place of a candle's own decision.
   */
  private Decision decision(Candle candle, HourPlan plan, TradeSignal signal) {
    Instant now = clock.instant();
    Instant key = now.truncatedTo(ChronoUnit.SECONDS).minus(FRAME.duration());
    if (FRAME.floor(key).equals(key)) {
      key = key.minusSeconds(1);
    }
    String reason =
        "While the world's gold market paused, gold on Delta moved %+.2f%%. Most of the time it comes back when that market opens again, so the trade goes the other way. It closes after 35 minutes at the latest."
            .formatted(plan.movePct());
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            plan.direction(),
            SetupType.GOLD_NIGHT_RETURN,
            CONVICTION,
            "The price moving on to the stop",
            "Fixed rule, the AI was not asked. " + reason,
            List.of("Gold at " + candle.close().toPlainString() + " five minutes before reopening"),
            reason);
    return new Decision(
        null,
        RULE.symbol(),
        FRAME,
        key,
        now,
        candle.close(),
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        judgement,
        null,
        null,
        signal);
  }
}
