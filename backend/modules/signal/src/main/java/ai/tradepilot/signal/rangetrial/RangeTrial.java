package ai.tradepilot.signal.rangetrial;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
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
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Runs the sideways trial (ADR-0146): checks each closed 15 minute candle against {@link
 * RangeTrialRule} and sends a trade through the same door as every other one, as the multi-day rule
 * does (ADR-0130). The AI is not asked.
 *
 * <p>It is a trial, so it is kept small: testnet only, the smallest order the exchange takes (the
 * execution module sees to that), one trade at a time, and it switches itself off after losing
 * {@link RangeTrialSettings#parkAtR()} times what a trade risks.
 */
@Service
public class RangeTrial {

  private static final Logger log = LoggerFactory.getLogger(RangeTrial.class);
  private static final Timeframe FRAME = Timeframe.M15;

  /** Shown with the trade; the rule has no opinion of its own, so the middle of 1 to 5. */
  private static final int CONVICTION = 3;

  private final RangeTrialRepository repository;
  private final RangeTrialSettings settings;
  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final InstrumentCatalog instruments;
  private final ExchangeGateway exchange;
  private final MarketHours marketHours;
  private final PositionSizer sizer;
  private final SignalSettings signals;
  private final DecisionRepository decisions;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** What the newest check of each market found, for the Trades page. */
  private final Map<String, String> notes = new ConcurrentHashMap<>();

  /** Both markets close their candles together; one at a time keeps "one trade at once" true. */
  private final ReentrantLock oneCheck = new ReentrantLock();

  /**
   * @param repository the switch, the results and facts about trades
   * @param settings the trial's limits
   * @param candles stored candles
   * @param indicators works out the ADX and the Bollinger bands
   * @param instruments contract specifications
   * @param exchange tells the testnet from the real exchange
   * @param marketHours when a market's trading pauses
   * @param sizer sizes the plan for the reference equity
   * @param signals risk and reference equity of a plan
   * @param decisions decision store
   * @param events publishes the signal
   * @param clock time source
   */
  public RangeTrial(
      RangeTrialRepository repository,
      RangeTrialSettings settings,
      CandleRepository candles,
      IndicatorCalculator indicators,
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
    this.candles = candles;
    this.indicators = indicators;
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
   * The trial as the Trades page shows it.
   *
   * @param enabled whether new trades may start
   * @param parkedItself whether it switched itself off because it lost too much
   * @param results results of all its closed trades
   * @param open trades running or waiting for their entry
   * @param parkAtR losses, in multiples of a trade's risk, that park it
   * @param reviewAfter closed trades after which the trader should decide
   * @param markets each market and what its newest check found
   */
  public record State(
      boolean enabled,
      boolean parkedItself,
      RangeTrialRepository.Results results,
      int open,
      BigDecimal parkAtR,
      int reviewAfter,
      List<Market> markets) {}

  /**
   * One followed market.
   *
   * @param symbol instrument
   * @param note what the newest check found, or {@code null} before the first one
   */
  public record Market(String symbol, String note) {}

  /**
   * The switch, the results and the markets.
   *
   * @return the state
   */
  public State state() {
    RangeTrialRepository.Switch now = current();
    return new State(
        now.enabled(),
        now.parkedItself(),
        repository.resultsSince(Instant.EPOCH),
        repository.open(),
        settings.parkAtR(),
        settings.reviewAfter(),
        settings.symbols().stream().map(s -> new Market(s, notes.get(s))).toList());
  }

  /**
   * Starts or parks the trial. A running trade keeps its stop, target and time limit. Switching it
   * on again starts counting losses toward parking from zero.
   *
   * @param enabled {@code true} to let new trades start
   */
  public void switchTo(boolean enabled) {
    repository.save(new RangeTrialRepository.Switch(enabled, false, clock.instant()));
    log.info("Sideways trial switched {}", enabled ? "on" : "off");
  }

  /**
   * Checks the rule when a 15 minute candle closes, on its own thread like the AI's reads. A close
   * seen late (the computer slept) starts nothing, because its price is old.
   *
   * @param event the closed candle
   */
  @Async
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle candle = event.candle();
    if (candle.timeframe() != FRAME
        || event.late()
        || !settings.symbols().contains(candle.symbol())) {
      return;
    }
    oneCheck.lock();
    try {
      check(candle);
    } catch (RuntimeException e) {
      note(candle.symbol(), "The last check failed; the next one runs in 15 minutes.");
      log.error("Sideways trial check of {} failed", candle.symbol(), e);
    } finally {
      oneCheck.unlock();
    }
  }

  /** The switch as stored, or its start value. */
  private RangeTrialRepository.Switch current() {
    return repository
        .findSwitch()
        .orElseGet(() -> new RangeTrialRepository.Switch(settings.enabled(), false, Instant.EPOCH));
  }

  /** Applies the rule to the newest candle and sends the trade when nothing stands in its way. */
  private void check(Candle newest) {
    String symbol = newest.symbol();
    if (!running()) {
      return;
    }
    List<Candle> history =
        candles.findLatest(symbol, FRAME, newest.closeTime(), RangeTrialRule.CANDLES);
    if (history.size() < RangeTrialRule.CANDLES
        || !history.getLast().openTime().equals(newest.openTime())) {
      note(symbol, "Not enough price history yet.");
      return;
    }
    RangeTrialRule.Reading reading = RangeTrialRule.read(indicators.calculate(history));
    if (!reading.sideways()) {
      note(symbol, "Not sideways right now, so it waits.");
      return;
    }
    if (reading.plan() == null) {
      note(symbol, "Sideways, but the price has not stretched far enough to trade.");
      return;
    }
    Optional<String> blocker = blocker(newest);
    if (blocker.isPresent()) {
      note(symbol, "There was a chance, but no trade started: " + blocker.get());
      log.info(
          "Sideways trial {} {} skipped: {}", symbol, reading.plan().direction(), blocker.get());
      return;
    }
    send(newest, reading.plan());
  }

  /** Whether the trial runs; it parks itself here once it has lost too much. */
  private boolean running() {
    RangeTrialRepository.Switch now = current();
    if (!now.enabled()) {
      return false;
    }
    RangeTrialRepository.Results since = repository.resultsSince(now.changedAt());
    if (since.r().compareTo(settings.parkAtR().negate()) > 0) {
      return true;
    }
    repository.save(new RangeTrialRepository.Switch(false, true, clock.instant()));
    log.warn(
        "Sideways trial parked itself: {} closed trades lost {} times the risk of one (limit {})",
        since.closed(),
        since.r().negate(),
        settings.parkAtR());
    return false;
  }

  /** Why a chance may not become a trade now, or empty. */
  private Optional<String> blocker(Candle candle) {
    String symbol = candle.symbol();
    if (!exchange.isTestnet()) {
      return Optional.of("the trial only runs on the testnet account.");
    }
    Optional<String> closed = marketHours.closedReason(symbol, clock.instant());
    if (closed.isPresent()) {
      return closed;
    }
    if (repository.marketTaken(symbol)) {
      return Optional.of("another trade is running on this market.");
    }
    if (repository.open() >= settings.maxOpen()) {
      return Optional.of("the trial already has a trade open.");
    }
    // As in the tested rule, the candle in which a trade ended cannot start the next one.
    if (repository.lastClosed(symbol).filter(at -> at.isAfter(candle.openTime())).isPresent()) {
      return Optional.of("the last one ended only minutes ago.");
    }
    return Optional.empty();
  }

  /** Stores the decision and publishes its signal. */
  private void send(Candle candle, RangeTrialRule.Plan plan) {
    Instrument instrument = instruments.get(candle.symbol());
    Optional<TradeLevels> planned =
        RangeTrialRule.levels(plan, candle.close(), instrument.tickSize());
    if (planned.isEmpty()) {
      note(candle.symbol(), "The range is too narrow to trade.");
      return;
    }
    TradeLevels levels = planned.get();
    BigDecimal contractValue =
        instrument.contractValue() == null ? BigDecimal.ONE : instrument.contractValue();
    PositionSize size =
        sizer.size(
            levels.entry(),
            levels.stop(),
            contractValue,
            signals.referenceEquity(),
            signals.riskPct(),
            signals.maxLeverage());
    TradeSignal signal =
        new TradeSignal(
                plan.direction(),
                SetupType.RANGE_TRIAL,
                CONVICTION,
                levels,
                size,
                signals.referenceEquity(),
                SignalTracking.created(),
                null)
            .withHorizon(new TradeHorizon(TradingStyle.INTRADAY, FRAME, null));
    Decision stored = decisions.save(decision(candle, plan.direction(), signal));
    note(candle.symbol(), "A trade was passed on to the safety checks.");
    log.info(
        "SIDEWAYS TRIAL -> signal #{} {} {}: entry {} stop {} target {}",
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
   * The stored decision. As for a multi-day breakout, its candle key is this moment minus one
   * candle and never a candle boundary, so it cannot take the place of a candle's own AI decision.
   */
  private Decision decision(Candle candle, Direction direction, TradeSignal signal) {
    Instant now = clock.instant();
    Instant key = now.truncatedTo(ChronoUnit.SECONDS).minus(FRAME.duration());
    if (FRAME.floor(key).equals(key)) {
      key = key.minusSeconds(1);
    }
    String reason =
        "The market is moving sideways and the price stretched toward the %s of its 4-day range. The plan is a move back across the range. If the range breaks instead, the stop ends it."
            .formatted(direction == Direction.LONG ? "bottom" : "top");
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            direction,
            SetupType.RANGE_TRIAL,
            CONVICTION,
            "The price reaching the stop before the target",
            "Fixed rule on trial, the AI was not asked. " + reason,
            List.of("15 minute close at " + candle.close().toPlainString()),
            reason);
    return new Decision(
        null,
        candle.symbol(),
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

  /** Remembers what the newest check found. */
  private void note(String symbol, String text) {
    notes.put(symbol, text);
  }
}
