package ai.tradepilot.signal.adopted;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.claude.SetupPromptBuilder;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.ConditionalOnMarketDataEnabled;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.basis.StrategyName;
import ai.tradepilot.signal.checklist.ChecklistInputs;
import ai.tradepilot.signal.checklist.ChecklistScorer;
import ai.tradepilot.signal.checklist.NextEvent;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.decision.TradeHorizon;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import ai.tradepilot.signal.pipeline.DecisionPipeline;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Runs the strategies the trader adopted, up to one scalp, one intraday and one swing strategy per
 * market, beside the AI's own reads (ADR-0136).
 *
 * <p>Before, an adopted strategy took the place of the AI's reads, and only the one for the
 * market's current trading style ran. Now every filled slot is checked at each close of its own
 * candle size, and the AI keeps reading the market as if no strategy were adopted.
 *
 * <ol>
 *   <li>The strategy's entry rule, the same code the strategy search tested, runs on the closed
 *       candle. No signal: nothing is stored, only {@link #checks() what was seen} is remembered.
 *   <li>A signal is always stored, taken or not, so the trader sees what became of it. It is not
 *       taken when another trade already runs on the market (one trade per market). With the real
 *       account the AI is asked once and must agree; on the testnet it is not asked, because a test
 *       found no sign that its veto keeps the better trades (ADR-0143).
 *   <li>A taken signal goes through the same door as every other trade: the discipline gate, sizing
 *       from the wallet and the kill switch. It exits as it was tested (ADR-0031).
 * </ol>
 *
 * <p>A strategy on trial only practises: its signals are stored, never traded (ADR-0148).
 *
 * <p>When two strategies signal at once, the longer trade is tried first; whichever trade reaches
 * the account first holds the market.
 */
@Service
@ConditionalOnMarketDataEnabled
public class AdoptedStrategyRunner {

  private static final Logger log = LoggerFactory.getLogger(AdoptedStrategyRunner.class);
  private static final String CORRELATION_ID = "correlationId";

  /** Longest trades first: costs weigh least on them. */
  private static final List<TradingStyle> ORDER =
      List.of(TradingStyle.SWING, TradingStyle.INTRADAY, TradingStyle.SCALP);

  private final AdoptedStrategies adopted;
  private final StrategyTrades trades;
  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;
  private final MarketContextService context;
  private final SetupJudge judge;
  private final SetupEvaluator evaluator;
  private final ChecklistScorer checklist;
  private final EventCalendar calendar;
  private final InstrumentCatalog instruments;
  private final DecisionRepository decisions;
  private final ApplicationEventPublisher events;
  private final SignalSettings settings;
  private final TradingStyleService styles;
  private final MarketHours marketHours;
  private final EntryFilters filters;
  private final OrderFlowCheck flow;
  private final AdoptedStrategySettings approval;
  private final ExchangeGateway exchange;
  private final Clock clock;

  private TradeTypeSettings tradeTypes = TradeTypeSettings.defaults();

  /** The newest check of each slot since the app started, for the Strategies page. */
  private final Map<String, Check> checks = new ConcurrentHashMap<>();

  /**
   * @param adopted the strategies in use
   * @param trades whether a market is taken
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier; strategies were tested standing aside in choppy markets
   * @param context funding, open interest and news for the AI
   * @param judge asks the AI whether it agrees
   * @param evaluator code rules for an adopted strategy's fixed stop and target
   * @param checklist pre-trade checklist scorer
   * @param calendar high-impact events for the checklist
   * @param instruments contract specifications
   * @param decisions decision store
   * @param events event publisher
   * @param settings signal settings
   * @param styles the limits of each trading style
   * @param marketHours when a market's trading pauses
   * @param filters busy hours and the big-picture check, when switched on for a style
   * @param flow the buyers vs sellers check
   * @param approval whether the AI must agree on the testnet too
   * @param exchange tells the testnet from the real account
   * @param clock time source
   */
  public AdoptedStrategyRunner(
      AdoptedStrategies adopted,
      StrategyTrades trades,
      CandleRepository candles,
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      MarketContextService context,
      SetupJudge judge,
      SetupEvaluator evaluator,
      ChecklistScorer checklist,
      EventCalendar calendar,
      InstrumentCatalog instruments,
      DecisionRepository decisions,
      ApplicationEventPublisher events,
      SignalSettings settings,
      TradingStyleService styles,
      MarketHours marketHours,
      EntryFilters filters,
      OrderFlowCheck flow,
      AdoptedStrategySettings approval,
      ExchangeGateway exchange,
      Clock clock) {
    this.adopted = adopted;
    this.trades = trades;
    this.candles = candles;
    this.indicators = indicators;
    this.regimes = regimes;
    this.context = context;
    this.judge = judge;
    this.evaluator = evaluator;
    this.checklist = checklist;
    this.calendar = calendar;
    this.instruments = instruments;
    this.decisions = decisions;
    this.events = events;
    this.settings = settings;
    this.styles = styles;
    this.marketHours = marketHours;
    this.filters = filters;
    this.flow = flow;
    this.approval = approval;
    this.exchange = exchange;
    this.clock = clock;
  }

  /**
   * Leaves out trade types a market does not take (ADR-0193).
   *
   * @param settings the types each market takes
   */
  @Autowired(required = false)
  public void useTradeTypes(TradeTypeSettings settings) {
    this.tradeTypes = settings == null ? TradeTypeSettings.defaults() : settings;
  }

  /**
   * What the newest check of one slot found.
   *
   * @param symbol instrument
   * @param style the slot
   * @param at when
   * @param note one plain sentence
   */
  public record Check(String symbol, TradingStyle style, Instant at, String note) {}

  /** One closed candle with everything read from its chart. */
  private record Reading(
      Candle closed,
      List<Candle> history,
      IndicatorSnapshot indicators,
      RegimeAssessment regime,
      Instant closeTime) {}

  /** A strategy's signal on a closed candle, before anyone was asked. */
  private record Fired(
      Reading reading, TradingStyle style, AdoptedStrategy strategy, Direction direction) {

    /**
     * The signal in plain words, for example "Your swing strategy Copper Bison (Breakout) signals a
     * buy".
     */
    String words() {
      return "Your %s strategy %s (%s%s) signals a %s"
          .formatted(
              style.name().toLowerCase(Locale.ROOT),
              StrategyNickname.of(strategy),
              StrategyName.of(strategy.family()).name(),
              strategy.regime() == null
                  ? ""
                  : ", for %s markets".formatted(StrategyCandidate.plainMarket(strategy.regime())),
              direction == Direction.LONG ? "buy" : "sell");
    }
  }

  /**
   * The newest check of each filled slot since the app started.
   *
   * @return the checks, by market and then style
   */
  public List<Check> checks() {
    return checks.values().stream()
        .sorted(Comparator.comparing(Check::symbol).thenComparing(Check::style))
        .toList();
  }

  /**
   * Entry point: a candle closed. Checks every strategy that runs on this market and candle size,
   * on its own virtual thread, so the AI's own read is never delayed.
   *
   * @param event the closed candle
   */
  @Async
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle closed = event.candle();
    MDC.put(CORRELATION_ID, UUID.randomUUID().toString());
    try {
      for (TradingStyle style : ORDER) {
        adopted
            .forSignals(closed.symbol(), style)
            .filter(s -> s.timeframe() == closed.timeframe())
            .ifPresent(s -> guarded(style, s, event));
      }
    } catch (RuntimeException e) {
      log.error("Could not read the adopted strategies of {}", closed.symbol(), e);
    } finally {
      MDC.remove(CORRELATION_ID);
    }
  }

  /** Checks one slot; a failure is noted and never stops the other slots. */
  private void guarded(TradingStyle style, StrategyInForce strategy, CandleClosedEvent event) {
    Candle closed = event.candle();
    try {
      if (event.late()) {
        // An old close starts nothing: its price is gone (ADR-0081).
        note(closed, style, "The last candle was seen too late, so it was not used.");
        return;
      }
      check(closed, style, strategy);
    } catch (DuplicateKeyException e) {
      log.info("{} {} signal of {} already stored", closed.symbol(), style, closed.openTime());
    } catch (RuntimeException e) {
      note(closed, style, "The last check failed; the next candle is checked again.");
      log.error("Check of the {} {} strategy failed", closed.symbol(), style, e);
    }
  }

  /**
   * Runs one slot's strategy on a closed candle.
   *
   * @param closed the closed candle, of the strategy's own size
   * @param style the slot
   * @param strategy the strategy or playbook in the slot
   * @return the stored decision when the strategy signalled, else empty
   */
  Optional<Decision> check(Candle closed, TradingStyle style, StrategyInForce strategy) {
    if (decisions.exists(closed.symbol(), closed.timeframe(), key(closed, style))) {
      return Optional.empty();
    }
    Optional<String> off = tradeTypes.closedReason(closed.symbol(), style);
    if (off.isPresent()) {
      return nothing(closed, style, off.get());
    }
    Instant closeTime = closed.openTime().plus(closed.timeframe().duration());
    Optional<String> paused =
        marketHours
            .closedReason(closed.symbol(), closeTime)
            .or(() -> filters.quietReason(style, closeTime));
    if (paused.isPresent()) {
      return nothing(closed, style, paused.get());
    }
    List<Candle> history =
        candles.findLatest(
            closed.symbol(), closed.timeframe(), closed.closeTime(), settings.lookbackBars());
    if (history.size() < indicators.settings().minBars()) {
      return nothing(closed, style, "Not enough price history yet.");
    }
    IndicatorSeries series = indicators.calculate(history);
    RegimeAssessment regime = regimes.classify(series);
    Reading reading =
        new Reading(closed, history, series.snapshotAt(series.lastIndex()), regime, closeTime);
    if (regime.regime() == MarketRegime.CHAOTIC) {
      return nothing(closed, style, "The market is choppy, so it stands aside, as it was tested.");
    }
    PlaybookRegime market = PlaybookRegime.ofLabel(regime.regime().name());
    Optional<AdoptedStrategy> part = strategy.forRegime(market);
    if (part.isEmpty()) {
      return nothing(
          closed,
          style,
          "Your playbook has no strategy for %s markets, so it stands aside."
              .formatted(StrategyCandidate.plainMarket(market)));
    }
    byte fired = signal(part.get(), reading);
    if (fired == 0) {
      return nothing(
          closed, style, "No signal on the last %s candle.".formatted(closed.timeframe().code()));
    }
    Direction direction = fired > 0 ? Direction.LONG : Direction.SHORT;
    if (part.get().withTrendOnly() && !withTrend(direction, regime.regime())) {
      return nothing(closed, style, "It signalled against the trend, which it does not trade.");
    }
    Decision stored = act(new Fired(reading, style, part.get(), direction));
    note(
        closed,
        style,
        stored.outcome() == DecisionOutcome.SIGNAL
            ? "It signalled, and the trade was passed on to the safety checks."
            : "Not traded: " + stored.skipDetail());
    return Optional.of(stored);
  }

  /** The strategy's entry rule on the newest candle: 1 buy, -1 sell, 0 nothing. */
  private static byte signal(AdoptedStrategy strategy, Reading reading) {
    return signal(strategy, reading.history());
  }

  /**
   * The strategy's entry rule on the newest of these candles.
   *
   * @param strategy the strategy
   * @param history candles of its own size, oldest first
   * @return 1 buy, -1 sell, 0 nothing
   */
  static byte signal(AdoptedStrategy strategy, List<Candle> history) {
    Candle closed = history.getLast();
    Bars bars = Bars.of(closed.symbol(), closed.timeframe(), history);
    byte[] signals =
        SetupRules.signals(strategy.family(), strategy.params(), new IndicatorCache(bars));
    return signals[signals.length - 1];
  }

  /** Takes a signal, or stores why not. */
  private Decision act(Fired fired) {
    String symbol = fired.reading().closed().symbol();
    log.info(
        "{} adopted strategy {} ({}) signals {}",
        symbol,
        fired.strategy().id(),
        fired.strategy().candidateId(),
        fired.direction());
    if (adopted.onTrial(fired.strategy().id())) {
      return skip(
          fired,
          null,
          SkipReason.ON_TRIAL,
          fired.words()
              + ". It is new and still on trial, so this was practice, without an order.");
    }
    BigPicture bigPicture = filters.bigPicture(symbol, fired.reading().closeTime()).orElse(null);
    if (trades.marketTaken(symbol)) {
      return skip(fired, bigPicture, SkipReason.MARKET_TAKEN, taken(fired));
    }
    Optional<String> against =
        filters.bigPictureConflict(fired.style(), fired.direction(), bigPicture);
    if (against.isPresent()) {
      return skip(
          fired,
          bigPicture,
          SkipReason.BIG_PICTURE_DISAGREES,
          fired.words() + ". " + against.get());
    }
    Instrument instrument = instruments.get(symbol);
    StyleProfile profile = styles.settings().profile(fired.style());
    if (evaluate(fired, asIfAgreed(fired, profile), instrument, profile)
        instanceof Evaluation.Rejected r) {
      return skip(fired, bigPicture, r.reason(), fired.words() + ". " + r.detail());
    }
    return decide(fired, bigPicture, instrument, profile);
  }

  /** Whether a signal needs the AI's yes: always with real money, on the testnet by choice. */
  private boolean aiMustAgree() {
    return approval.aiMustAgreeOnTestnet() || !exchange.isTestnet();
  }

  /**
   * Applies the last checks, with the AI's verdict where it is needed, and stores and sends the
   * trade when they pass. What the AI would have been asked is kept either way, so its opinion on
   * these trades, news and order book included, can be tested later.
   */
  private Decision decide(
      Fired fired, BigPicture bigPicture, Instrument instrument, StyleProfile profile) {
    Reading reading = fired.reading();
    Candle closed = reading.closed();
    String symbol = closed.symbol();
    DerivativesStats derivatives = context.derivatives(symbol).orElse(null);
    MarketNews news = context.news(symbol);
    SetupRequest question = request(fired, instrument, derivatives, news);
    boolean asked = aiMustAgree();
    JudgeResult answer =
        asked ? judge.judge(question) : new JudgeResult.Judged(notAsked(fired, profile), null);
    Outcome outcome =
        switch (answer) {
          case JudgeResult.Unavailable u ->
              Outcome.skipped(
                  SkipReason.AI_UNAVAILABLE,
                  fired.words()
                      + ", but the AI could not be asked. "
                      + u.code()
                      + ": "
                      + u.detail(),
                  null,
                  u.call());
          case JudgeResult.Judged j ->
              switch (flow.apply(symbol, evaluate(fired, j.judgement(), instrument, profile))) {
                case Evaluation.Rejected r ->
                    Outcome.skipped(
                        r.reason(),
                        fired.words() + ", but it was not taken. " + r.detail(),
                        j.judgement(),
                        j.call());
                // The AI took some seconds; another trade may hold the market by now.
                case Evaluation.Accepted a when trades.marketTaken(symbol) ->
                    Outcome.skipped(SkipReason.MARKET_TAKEN, taken(fired), j.judgement(), j.call());
                case Evaluation.Accepted a ->
                    new Outcome(
                        scored(fired, a.signal(), derivatives),
                        null,
                        null,
                        j.judgement(),
                        j.call());
              };
        };
    Decision stored = record(decision(fired, bigPicture, derivatives, outcome, asked));
    if (news.hasAny()) {
      decisions.attachNews(stored.id(), news);
    }
    decisions.attachFacts(stored.id(), question);
    if (answer.replay() != null) decisions.attachReplay(stored.id(), answer.replay());
    publish(stored);
    return stored;
  }

  /** What became of a signal: a trade plan, or the reason there is none. */
  private record Outcome(
      TradeSignal signal,
      SkipReason reason,
      String detail,
      SetupJudgement judgement,
      AiCallInfo call) {

    /** A signal that is not traded. */
    static Outcome skipped(
        SkipReason reason, String detail, SetupJudgement judgement, AiCallInfo call) {
      return new Outcome(null, reason, detail, judgement, call);
    }
  }

  /** The question for the AI: the strategy's signal with its fixed stop and target. */
  private SetupRequest request(
      Fired fired, Instrument instrument, DerivativesStats derivatives, MarketNews news) {
    Reading reading = fired.reading();
    Candle closed = reading.closed();
    List<Candle> history = reading.history();
    SetupRequest request =
        new SetupRequest(
            closed.symbol(),
            closed.timeframe(),
            closed.openTime(),
            reading.regime(),
            reading.indicators(),
            derivatives,
            history.subList(Math.max(0, history.size() - settings.recentCandles()), history.size()),
            news,
            StrategyCandidate.of(
                fired.strategy(), fired.direction(), closed.close(), instrument.tickSize()),
            null,
            null);
    String inputs = context.marketInputs(closed.symbol());
    String meter = flow.describe(closed.symbol());
    return request.withMarketInputs(
        inputs == null || inputs.isBlank()
            ? meter
            : meter.isEmpty() ? inputs : inputs.strip() + "\n" + meter);
  }

  /** Applies the code rules for an adopted strategy to a verdict. */
  private Evaluation evaluate(
      Fired fired, SetupJudgement judgement, Instrument instrument, StyleProfile profile) {
    return evaluator.evaluateAdopted(
        judgement,
        fired.direction(),
        fired.reading().closed().close(),
        instrument,
        profile,
        fired.strategy());
  }

  /** The plan with its trade type and checklist score. */
  private TradeSignal scored(Fired fired, TradeSignal signal, DerivativesStats derivatives) {
    Reading reading = fired.reading();
    List<Candle> history = reading.history();
    BigDecimal before =
        history.size() > DecisionPipeline.OI_PRICE_LOOKBACK
            ? history.get(history.size() - 1 - DecisionPipeline.OI_PRICE_LOOKBACK).close()
            : null;
    return signal
        .withHorizon(
            new TradeHorizon(
                fired.style(),
                // The strategy's own candles: its time limit is counted in them.
                reading.closed().timeframe(),
                BigDecimal.valueOf(reading.indicators().atr14()).setScale(4, RoundingMode.HALF_UP)))
        .withChecklist(
            checklist.score(
                new ChecklistInputs(
                    signal.direction(),
                    reading.regime().regime(),
                    signal.levels().rewardToRisk(),
                    signal.conviction(),
                    reading.indicators(),
                    derivatives,
                    reading.closed().close(),
                    before,
                    NextEvent.title(calendar, clock.instant(), DecisionPipeline.EVENT_LOOKAHEAD))));
  }

  /** Stores and announces a signal that is not traded and was not shown to the AI. */
  private Decision skip(Fired fired, BigPicture bigPicture, SkipReason reason, String detail) {
    Decision stored =
        record(
            decision(fired, bigPicture, null, Outcome.skipped(reason, detail, null, null), false));
    publish(stored);
    return stored;
  }

  /** Stores a decision and logs it. */
  private Decision record(Decision decision) {
    Decision stored = decisions.save(decision);
    if (stored.outcome() == DecisionOutcome.SIGNAL) {
      TradeSignal s = stored.signal();
      log.info(
          "ADOPTED STRATEGY -> signal #{} {} {}: entry {} stop {} target {}",
          stored.id(),
          stored.symbol(),
          s.direction(),
          s.levels().entry(),
          s.levels().stop(),
          s.levels().target1());
    } else {
      log.info(
          "Adopted strategy signal #{} {} not traded: {} ({})",
          stored.id(),
          stored.symbol(),
          stored.skipReason(),
          stored.skipDetail());
    }
    return stored;
  }

  /** Announces a stored decision like every other one. */
  private void publish(Decision stored) {
    if (stored.outcome() == DecisionOutcome.SIGNAL) {
      events.publishEvent(new SignalCreatedEvent(stored));
    }
    events.publishEvent(new DecisionRecordedEvent(stored));
  }

  /** Builds the decision row. */
  private Decision decision(
      Fired fired,
      BigPicture bigPicture,
      DerivativesStats derivatives,
      Outcome outcome,
      boolean asked) {
    Reading reading = fired.reading();
    Candle closed = reading.closed();
    return new Decision(
        null,
        closed.symbol(),
        closed.timeframe(),
        key(closed, fired.style()),
        clock.instant(),
        closed.close(),
        reading.regime().regime(),
        reading.regime().reason(),
        reading.indicators(),
        derivatives,
        outcome.signal() == null ? DecisionOutcome.SKIPPED : DecisionOutcome.SIGNAL,
        outcome.reason(),
        outcome.detail(),
        outcome.judgement(),
        outcome.call(),
        asked ? SetupPromptBuilder.PROMPT_VERSION : null,
        outcome.signal(),
        bigPicture,
        null);
  }

  /**
   * The candle key of a slot's decision. A candle has one decision (the AI's), so a slot's key is
   * the candle's open time plus 1 to 3 milliseconds: still inside the candle, the same for a
   * repeated event, and never the key of a fired ready trade, which is a whole second.
   */
  static Instant key(Candle closed, TradingStyle style) {
    return closed.openTime().plusMillis(1L + style.ordinal());
  }

  /** Remembers a check that led to nothing. */
  private Optional<Decision> nothing(Candle closed, TradingStyle style, String text) {
    note(closed, style, text);
    return Optional.empty();
  }

  /** Remembers what the newest check of a slot found. */
  private void note(Candle closed, TradingStyle style, String text) {
    log.debug("{} {} strategy: {}", closed.symbol(), style, text);
    checks.put(
        closed.symbol() + "|" + style, new Check(closed.symbol(), style, clock.instant(), text));
  }

  /** Why a signal on a taken market is not traded. */
  private static String taken(Fired fired) {
    return fired.words()
        + ", but another trade is already running on this market. Only one can run at a time.";
  }

  /** A verdict as if the AI agreed at the style's minimum conviction, for the check before it. */
  private static SetupJudgement asIfAgreed(Fired fired, StyleProfile profile) {
    return new SetupJudgement(
        true,
        fired.direction(),
        SetupEvaluator.setupTypeOf(fired.strategy().family()),
        profile.minConviction(),
        "-",
        StrategyCandidate.reason(fired.strategy(), fired.direction()),
        List.of(),
        null);
  }

  /**
   * The verdict stored when the AI is not needed. It has the style's minimum conviction, so the
   * trade gets no extra size for an opinion nobody gave.
   */
  private static SetupJudgement notAsked(Fired fired, StyleProfile profile) {
    String reason = StrategyCandidate.reason(fired.strategy(), fired.direction());
    return new SetupJudgement(
        true,
        fired.direction(),
        SetupEvaluator.setupTypeOf(fired.strategy().family()),
        profile.minConviction(),
        "The price reaching the stop before the target",
        "Your strategy's own signal, the AI was not asked. " + reason,
        List.of(),
        fired.words() + ".");
  }

  /** {@code true} when a direction follows the trend label (a long in an uptrend). */
  static boolean withTrend(Direction direction, MarketRegime regime) {
    return direction == Direction.LONG
        ? regime == MarketRegime.TRENDING_UP
        : regime == MarketRegime.TRENDING_DOWN;
  }
}
