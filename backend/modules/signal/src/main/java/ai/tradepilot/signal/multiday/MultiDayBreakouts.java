package ai.tradepilot.signal.multiday;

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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Watches for multi-day breakouts and sends them on as signals (ADR-0130, ADR-0145).
 *
 * <p>Each closed 1 hour candle is checked against the rule. A breakout of the last day that started
 * no trade, mostly because the app was off, is joined late when its move still runs (ADR-0208). A
 * breakout becomes a stored decision and a {@link SignalCreatedEvent}, so it goes through the same
 * door as the AI's trades: the discipline gate, sizing from the wallet, the kill switch and one
 * trade per market. The AI is not asked.
 *
 * <p>Only on the testnet: with the real account in use nothing is sent. The rule's edge is small
 * and unproven, so real money would need its own decision.
 */
@Service
public class MultiDayBreakouts {

  private static final Logger log = LoggerFactory.getLogger(MultiDayBreakouts.class);
  private static final Timeframe FRAME = Timeframe.H1;

  /** Shown with the trade; the rule has no opinion of its own, so the middle of 1 to 5. */
  private static final int CONVICTION = 3;

  private final MultiDayRepository repository;
  private final MultiDaySettings settings;
  private final CandleRepository candles;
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

  /**
   * @param repository the switch and facts about trades
   * @param settings the rule's numbers
   * @param candles stored candles
   * @param instruments contract specifications
   * @param exchange tells the testnet from the real exchange
   * @param marketHours when a market's trading pauses
   * @param sizer sizes the plan for the reference equity
   * @param signals risk and reference equity of a plan
   * @param decisions decision store
   * @param events publishes the signal
   * @param clock time source
   */
  public MultiDayBreakouts(
      MultiDayRepository repository,
      MultiDaySettings settings,
      CandleRepository candles,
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
   * One followed market.
   *
   * @param symbol instrument
   * @param buyAbove an hourly close above this starts a buy; {@code null} with too few candles
   * @param sellBelow an hourly close below this starts a sell; {@code null} with too few candles
   * @param startsInPauses whether a trade may also start at weekends and on holidays
   * @param note what the newest check found, or {@code null} before the first one
   */
  public record Market(
      String symbol,
      BigDecimal buyAbove,
      BigDecimal sellBelow,
      boolean startsInPauses,
      String note) {}

  /**
   * Whether new multi-day trades may start.
   *
   * @return the trader's choice, or the configured start value
   */
  public boolean enabled() {
    return repository.findEnabled().orElse(settings.enabled());
  }

  /**
   * Switches new multi-day trades on or off. A running one keeps its stop and target.
   *
   * @param enabled {@code true} to let new trades start
   */
  public void switchTo(boolean enabled) {
    repository.saveEnabled(enabled, clock.instant());
    log.info("Multi-day trades switched {}", enabled ? "on" : "off");
  }

  /**
   * Most multi-day trades open at once.
   *
   * @return the configured limit
   */
  public int maxOpen() {
    return settings.maxOpen();
  }

  /**
   * The followed markets with the prices that would start a trade.
   *
   * @return one entry per market
   */
  public List<Market> markets() {
    Instant now = clock.instant();
    return settings.symbols().stream()
        .map(symbol -> {
          Optional<MultiDayRule.Range> range =
              MultiDayRule.range(
                  candles.findLatest(symbol, FRAME, now, settings.candlesForRange()), settings);
          return new Market(
              symbol,
              range.map(MultiDayRule.Range::high).orElse(null),
              range.map(MultiDayRule.Range::low).orElse(null),
              settings.startsInPauses(symbol),
              notes.get(symbol));
        })
        .toList();
  }

  /**
   * The trades that would start at a market's two start prices.
   *
   * @param buy entry, stop and target of a buy at the upper price
   * @param sell the same of a sell at the lower price
   */
  public record StartPlans(TradeLevels buy, TradeLevels sell) {}

  /**
   * Both trades a market may start next, worked out as if it broke out right at its start price.
   *
   * @param symbol one of the followed markets
   * @return the trades, or empty with too few candles or when the rule does not follow the market
   */
  public Optional<StartPlans> plans(String symbol) {
    if (!settings.symbols().contains(symbol)) {
      return Optional.empty();
    }
    List<Candle> history =
        candles.findLatest(symbol, FRAME, clock.instant(), settings.candlesNeeded());
    if (history.size() < settings.candlesNeeded()) {
      return Optional.empty();
    }
    BigDecimal dayRange = MultiDayRule.dayRange(history, settings);
    BigDecimal tick = instruments.get(symbol).tickSize();
    return MultiDayRule.range(history, settings)
        .map(r ->
            new StartPlans(
                MultiDayRule.levels(Direction.LONG, r.high(), dayRange, tick, settings),
                MultiDayRule.levels(Direction.SHORT, r.low(), dayRange, tick, settings)));
  }

  /**
   * The followed markets.
   *
   * @return their symbols
   */
  public List<String> symbols() {
    return settings.symbols();
  }

  /**
   * Whether a market's trades may start while other trading pauses, at weekends and on holidays.
   *
   * @param symbol one of the followed markets
   * @return true when they may
   */
  public boolean startsInPauses(String symbol) {
    return settings.startsInPauses(symbol);
  }

  /**
   * Checks the rule when a 1 hour candle closes, on its own thread like the AI's reads. A close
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
    try {
      check(candle);
    } catch (RuntimeException e) {
      note(candle.symbol(), "The last check failed; the next one runs in an hour.");
      log.error("Multi-day check of {} failed", candle.symbol(), e);
    }
  }

  /** Applies the rule to the newest candle and sends the trade when nothing stands in its way. */
  private void check(Candle newest) {
    String symbol = newest.symbol();
    List<Candle> history =
        candles.findLatest(
            symbol, FRAME, newest.closeTime(), settings.candlesNeeded() + settings.joinHours());
    if (history.size() < settings.candlesNeeded()
        || !history.getLast().openTime().equals(newest.openTime())) {
      note(symbol, "Not enough price history yet.");
      return;
    }
    Optional<Direction> direction = MultiDayRule.breakout(history, settings);
    boolean late = direction.isEmpty();
    if (late) {
      direction = missed(symbol, history);
    }
    if (direction.isEmpty()) {
      note(symbol, "Still waiting for one of these prices.");
      return;
    }
    Optional<String> blocker = blocker(newest);
    if (blocker.isPresent()) {
      note(
          symbol,
          (late ? "A move from the last day can still be joined" : "The price broke out")
              + ", but no trade started: "
              + blocker.get());
      log.info("Multi-day breakout {} {} skipped: {}", symbol, direction.get(), blocker.get());
      return;
    }
    send(newest, direction.get(), MultiDayRule.dayRange(history, settings), late);
  }

  /**
   * A breakout of the last hours that started no trade, mostly because the app was off, and whose
   * move can still be joined (ADR-0208). One that was already sent on is never sent again.
   */
  private Optional<Direction> missed(String symbol, List<Candle> history) {
    if (settings.joinHours() == 0) {
      return Optional.empty();
    }
    Instant handled =
        Stream.of(repository.lastSignal(symbol), repository.lastClosed(symbol))
            .flatMap(Optional::stream)
            .max(Comparator.naturalOrder())
            .orElse(null);
    return MultiDayRule.missed(history, settings, handled);
  }

  /** Why a breakout may not become a trade now, or empty. */
  private Optional<String> blocker(Candle candle) {
    String symbol = candle.symbol();
    if (!enabled()) {
      return Optional.of("multi-day trades are switched off.");
    }
    if (!exchange.isTestnet()) {
      return Optional.of("they only run on the testnet account.");
    }
    // The rule was tested with weekend starts, so Bitcoin's are not paused (ADR-0207).
    if (!settings.startsInPauses(symbol)) {
      Optional<String> closed = marketHours.closedReason(symbol, clock.instant());
      if (closed.isPresent()) {
        return closed;
      }
    }
    if (repository.marketTaken(symbol)) {
      return Optional.of("another trade is running on this market.");
    }
    if (repository.open() >= settings.maxOpen()) {
      return Optional.of("the most multi-day trades allowed at once are already open.");
    }
    // As in the tested rule, the candle in which a trade ended cannot start the next one.
    if (repository.lastClosed(symbol).filter(at -> at.isAfter(candle.openTime())).isPresent()) {
      return Optional.of("the last one ended within this hour.");
    }
    return Optional.empty();
  }

  /** Stores the decision and publishes its signal. */
  private void send(Candle candle, Direction direction, BigDecimal dayRange, boolean late) {
    Instrument instrument = instruments.get(candle.symbol());
    TradeLevels levels =
        MultiDayRule.levels(direction, candle.close(), dayRange, instrument.tickSize(), settings);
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
                direction,
                SetupType.MULTI_DAY_BREAKOUT,
                CONVICTION,
                levels,
                size,
                signals.referenceEquity(),
                SignalTracking.created(),
                null)
            .withHorizon(new TradeHorizon(TradingStyle.SWING, FRAME, null));
    Decision stored = decisions.save(decision(candle, direction, signal, late));
    note(
        candle.symbol(),
        late
            ? "A move missed in the last day was joined late; the trade was passed on to the safety checks."
            : "The price broke out and a trade was passed on to the safety checks.");
    log.info(
        "MULTI-DAY BREAKOUT{} -> signal #{} {} {}: entry {} stop {} target {}",
        late ? " (joined late)" : "",
        stored.id(),
        stored.symbol(),
        direction,
        levels.entry(),
        levels.stop(),
        levels.target3());
    events.publishEvent(new SignalCreatedEvent(stored));
    events.publishEvent(new DecisionRecordedEvent(stored));
  }

  /**
   * The stored decision. As for a fired ready trade, its candle key is this moment minus one candle
   * and never a candle boundary, so it cannot take the place of a candle's own AI decision.
   */
  private Decision decision(Candle candle, Direction direction, TradeSignal signal, boolean late) {
    Instant now = clock.instant();
    Instant key = now.truncatedTo(ChronoUnit.SECONDS).minus(FRAME.duration());
    if (FRAME.floor(key).equals(key)) {
      key = key.minusSeconds(1);
    }
    String edge = direction == Direction.LONG ? "high" : "low";
    String reason =
        "The price closed beyond its 5-day %s%s, in the direction of its %d-day trend. The plan is to ride that move, with the stop %s times a usual day's range away and the target %s times as far as the stop."
            .formatted(
                edge,
                late
                    ? " within the last day and no trade started then, so this joins the move late"
                    : "",
                settings.trendDays(),
                settings.stopRanges().stripTrailingZeros().toPlainString(),
                settings.targetShare().stripTrailingZeros().toPlainString());
    SetupJudgement judgement =
        new SetupJudgement(
            true,
            direction,
            SetupType.MULTI_DAY_BREAKOUT,
            CONVICTION,
            "The price reaching the stop before the target",
            "Fixed rule, the AI was not asked. " + reason,
            List.of("Hourly close at " + candle.close().toPlainString()),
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
