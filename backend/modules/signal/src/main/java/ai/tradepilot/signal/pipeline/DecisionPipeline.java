package ai.tradepilot.signal.pipeline;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.CodeCandidate;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.judge.claude.SetupPromptBuilder;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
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
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.ConditionalOnMarketDataEnabled;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.ailed.AiLedRead;
import ai.tradepilot.signal.ailed.TypedPlanCheck;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.candidate.SetupDetector;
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
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import ai.tradepilot.signal.levelcalls.LevelOutlookBrief;
import ai.tradepilot.signal.priceaction.PriceActionAnalyst;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradeTypes;
import ai.tradepilot.signal.style.TradingStyleService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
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
 * Runs once per instrument per close of its trading style's candle size (Scalp 5 min, Intraday 15
 * min, Swing 1 hour, ADR-0029) and records exactly one decision (HLD "Autopilot decision
 * pipeline"):
 *
 * <ol>
 *   <li>skip while the instrument's underlying market is closed (gold at the weekend), no AI call;
 *   <li>Scalp waits for busy hours (London or New York open), no AI call (ADR-0033);
 *   <li>load candles and compute indicators;
 *   <li>label the regime and read the price action (ADR-0035); <b>chaotic means stay out</b>,
 *       without an AI call, unless the chart shows a price action setup (big fast moves are where
 *       sweeps and momentum breaks happen);
 *   <li>read the big picture (1 hour and 4 hour trends, ADR-0033); once code has a candidate, a
 *       scalp against it, or while it is mixed, is skipped without an AI call ({@code
 *       BIG_PICTURE_DISAGREES});
 *   <li>a price action setup (liquidity sweep, break and retest, momentum break, trend
 *       continuation) comes first, with the chart's own stop and next level; the big picture only
 *       holds back a continuation-type setup straight against an agreed bigger trend;
 *   <li>otherwise look for a code candidate (pullback, breakout, range reversal) and check its stop
 *       and reward with the style's rules; <b>no candidate means no AI call</b> ({@code
 *       NO_CODE_SETUP}) or the rule's own skip reason. When a strategy from the strategy lab is
 *       adopted for the instrument's style (ADR-0031), its own entry rule, fixed stop and target
 *       replace these. When a regime playbook is adopted (ADR-0032), the regime picks its trending
 *       or sideways strategy; a market kind without one means stand aside ({@code
 *       PLAYBOOK_STANDS_ASIDE});
 *   <li>no candidate (or a chaotic market, or a big picture against it) is no longer the end
 *       (ADR-0037): for an instrument the AI reads itself, at a steady pace (every 15 minutes by
 *       default) and within its share of the AI budget, the AI reads the levels, candles and news
 *       and may plan its own trade with its own stop and three targets, which code checks;
 *   <li>fetch funding, open interest, news and sentiment;
 *   <li>ask the AI to confirm or reject the candidate;
 *   <li>apply the code rules again to the AI's verdict: levels, reward-to-risk, size;
 *   <li>score the plan against the pre-trade checklist (Phase 2b, ADR-0020);
 *   <li>store the decision, taken or skipped, and publish events.
 * </ol>
 *
 * <p>Runs asynchronously (virtual threads), so a slow AI call never delays candle polling. A
 * repeated event for the same candle is ignored, so the AI is never asked twice. Active whenever
 * candle ingestion is on; without a Claude key it still records every candle (as {@code
 * AI_UNAVAILABLE} or {@code REGIME_CHAOTIC}).
 */
@Service
@ConditionalOnMarketDataEnabled
public class DecisionPipeline {

  private static final Logger log = LoggerFactory.getLogger(DecisionPipeline.class);
  private static final String CORRELATION_ID = "correlationId";

  /** The checklist's "event clear" item looks this far ahead (ADR-0020). */
  static final Duration EVENT_LOOKAHEAD = Duration.ofHours(2);

  /** The checklist's open-interest item compares the close with this many candles earlier. */
  static final int OI_PRICE_LOOKBACK = 4;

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
  private final SetupDetector detector;
  private final MarketHours marketHours;
  private final EntryFilters filters;
  private final PriceActionAnalyst priceAction;
  private final AiLedRead aiLed;
  private final Clock clock;

  /** The buyers vs sellers check (ADR-0079); off until Spring wires the real one. */
  private OrderFlowCheck flow = OrderFlowCheck.off();

  /** The AI's choice of scalp, intraday or swing (ADR-0114); {@code null} until Spring wires it. */
  private TypedPlanCheck typedPlans;

  /** The level facts (ADR-0122); {@code null} until Spring wires them. */
  private LevelOutlookBrief levelOutlook;

  /**
   * Without the entry filters (ADR-0033): for tests written before them.
   *
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param context funding and open interest
   * @param judge AI setup judge
   * @param evaluator code rules
   * @param checklist pre-trade checklist scorer
   * @param calendar high-impact events for the checklist
   * @param instruments contract specifications
   * @param decisions decision store
   * @param events event publisher
   * @param settings signal settings
   * @param styles each instrument's trading style
   * @param detector code setup detector
   * @param marketHours weekly market closures (gold weekend pause)
   * @param clock time source
   */
  public DecisionPipeline(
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
      SetupDetector detector,
      MarketHours marketHours,
      Clock clock) {
    this(
        candles,
        indicators,
        regimes,
        context,
        judge,
        evaluator,
        checklist,
        calendar,
        instruments,
        decisions,
        events,
        settings,
        styles,
        detector,
        marketHours,
        EntryFilters.off(),
        clock);
  }

  /**
   * With the entry filters (ADR-0033) and without price action: for tests written before ADR-0035.
   *
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param context funding and open interest
   * @param judge AI setup judge
   * @param evaluator code rules
   * @param checklist pre-trade checklist scorer
   * @param calendar high-impact events for the checklist
   * @param instruments contract specifications
   * @param decisions decision store
   * @param events event publisher
   * @param settings signal settings
   * @param styles each instrument's trading style
   * @param detector code setup detector
   * @param marketHours weekly market closures (gold weekend pause)
   * @param filters busy hours and the big-picture check
   * @param clock time source
   */
  public DecisionPipeline(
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
      SetupDetector detector,
      MarketHours marketHours,
      EntryFilters filters,
      Clock clock) {
    this(
        candles,
        indicators,
        regimes,
        context,
        judge,
        evaluator,
        checklist,
        calendar,
        instruments,
        decisions,
        events,
        settings,
        styles,
        detector,
        marketHours,
        filters,
        null,
        clock);
  }

  /**
   * With price action (ADR-0035) and without the AI's own read: for tests written before ADR-0037.
   *
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param context funding and open interest
   * @param judge AI setup judge
   * @param evaluator code rules
   * @param checklist pre-trade checklist scorer
   * @param calendar high-impact events for the checklist
   * @param instruments contract specifications
   * @param decisions decision store
   * @param events event publisher
   * @param settings signal settings
   * @param styles each instrument's trading style
   * @param detector code setup detector
   * @param marketHours weekly market closures (gold weekend pause)
   * @param filters busy hours and the big-picture check
   * @param priceAction price action analyst, or {@code null} for none
   * @param clock time source
   */
  public DecisionPipeline(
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
      SetupDetector detector,
      MarketHours marketHours,
      EntryFilters filters,
      PriceActionAnalyst priceAction,
      Clock clock) {
    this(
        candles,
        indicators,
        regimes,
        context,
        judge,
        evaluator,
        checklist,
        calendar,
        instruments,
        decisions,
        events,
        settings,
        styles,
        detector,
        marketHours,
        filters,
        priceAction,
        null,
        clock);
  }

  /**
   * The constructor Spring uses, with the entry filters (ADR-0033), price action (ADR-0035) and the
   * AI's own read (ADR-0037).
   *
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param context funding and open interest
   * @param judge AI setup judge
   * @param evaluator code rules
   * @param checklist pre-trade checklist scorer
   * @param calendar high-impact events for the checklist
   * @param instruments contract specifications
   * @param decisions decision store
   * @param events event publisher
   * @param settings signal settings
   * @param styles each instrument's trading style
   * @param detector code setup detector
   * @param marketHours weekly market closures (gold weekend pause)
   * @param filters busy hours and the big-picture check
   * @param priceAction price action analyst, or {@code null} for none
   * @param aiLed the AI's own read, or {@code null} for none
   * @param clock time source
   */
  @Autowired
  public DecisionPipeline(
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
      SetupDetector detector,
      MarketHours marketHours,
      EntryFilters filters,
      PriceActionAnalyst priceAction,
      AiLedRead aiLed,
      Clock clock) {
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
    this.detector = detector;
    this.marketHours = marketHours;
    this.filters = filters;
    this.priceAction = priceAction;
    this.aiLed = aiLed;
    this.clock = clock;
  }

  /**
   * Wires the buyers vs sellers check (ADR-0079). A setter, not a constructor argument, because the
   * check is optional and the pipeline already has constructors for tests written before it.
   *
   * @param flow the check
   */
  @Autowired(required = false)
  public void useOrderFlow(OrderFlowCheck flow) {
    this.flow = flow == null ? OrderFlowCheck.off() : flow;
  }

  /**
   * Lets the AI pick scalp, intraday or swing on its own reads, each checked on its own chart
   * (ADR-0114). Without it every own-read plan follows the instrument's trading style.
   *
   * @param check the typed plan check
   */
  @Autowired(required = false)
  public void useTradeTypes(TypedPlanCheck check) {
    this.typedPlans = check;
  }

  /**
   * Adds the level facts to every AI read (ADR-0122). A setter, because they are optional.
   *
   * @param outlook writes the levels ahead, this market's habits and the AI's own record
   */
  @Autowired(required = false)
  public void useLevelOutlook(LevelOutlookBrief outlook) {
    this.levelOutlook = outlook;
  }

  /** A chart read followed by the level facts for that close (ADR-0122), when there are any. */
  private String withLevels(String chart, Candle closed) {
    String levels =
        levelOutlook == null
            ? ""
            : levelOutlook.describe(
                closed.symbol(), closed.closeTime(), closed.close().doubleValue());
    return levels.isBlank() ? chart : (chart == null ? "" : chart.strip() + "\n") + levels.strip();
  }

  /**
   * The live market inputs for the AI (ADR-0047) followed by the buyers vs sellers line (ADR-0079).
   *
   * @param symbol instrument
   * @return the lines, or an empty string
   */
  private String marketInputs(String symbol) {
    String inputs = context.marketInputs(symbol);
    String meter = flow.describe(symbol);
    if (meter.isEmpty()) {
      return inputs;
    }
    return inputs == null || inputs.isBlank() ? meter : inputs.strip() + "\n" + meter;
  }

  /**
   * Entry point: a candle closed. Runs on its own virtual thread.
   *
   * @param event the closed candle
   */
  @Async
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle closed = event.candle();
    Timeframe chosen = styles.current(closed.symbol());
    if (closed.timeframe() != chosen
        && aiLed != null
        && aiLed.settings().covers(closed.symbol())
        && closed.timeframe() == aiLed.settings().base()) {
      if (event.late()) {
        log.info(
            "No own read of {} {}: seen {} s after it closed (late close)",
            closed.symbol(),
            closed.openTime(),
            event.lag().toSeconds());
        return;
      }
      MDC.put(CORRELATION_ID, UUID.randomUUID().toString());
      try {
        ownReadOnly(closed);
      } catch (DuplicateKeyException e) {
        log.info("Own read of {} {} already stored", closed.symbol(), closed.openTime());
      } catch (RuntimeException e) {
        log.error("Own read of {} {} failed", closed.symbol(), closed.openTime(), e);
      } finally {
        MDC.remove(CORRELATION_ID);
      }
      return;
    }
    if (closed.timeframe() != chosen) {
      log.debug(
          "Ignoring {} {} close: signals use {} candles",
          closed.symbol(),
          closed.timeframe().code(),
          chosen.code());
      return;
    }
    MDC.put(CORRELATION_ID, UUID.randomUUID().toString());
    try {
      if (event.late()) {
        skipLate(event.candle(), event.lag());
      } else {
        decide(event.candle());
      }
    } catch (DuplicateKeyException e) {
      log.info(
          "Decision for {} {} already stored by another run",
          event.candle().symbol(),
          event.candle().openTime());
    } catch (RuntimeException e) {
      log.error("Analysis of {} {} failed", event.candle().symbol(), event.candle().openTime(), e);
    } finally {
      MDC.remove(CORRELATION_ID);
    }
  }

  /**
   * Records a close that was seen too late as a skip, with no AI call and no ready trades (R08,
   * ADR-0081): after a restart, an outage or a slow exchange, the close price is minutes old, so a
   * read of it could arm a trade on the wrong side of the market. The next close is read as usual.
   *
   * @param closed the closed candle
   * @param lag how long after the close it was seen
   * @return the stored skip, or empty when this candle was already decided
   */
  public Optional<Decision> skipLate(Candle closed, Duration lag) {
    if (decisions.exists(closed.symbol(), closed.timeframe(), closed.openTime())) {
      log.info("{} {} already decided; ignoring late event", closed.symbol(), closed.openTime());
      return Optional.empty();
    }
    return Optional.of(
        record(
            new Draft(closed)
                .skip(
                    SkipReason.LATE_CLOSE,
                    "Candle seen %d s after it closed, so its prices are old; not read, the next close is."
                        .formatted(lag.toSeconds())),
            MarketNews.none()));
  }

  /**
   * Analyses one closed candle and stores the decision.
   *
   * @param closed the closed candle
   * @return the stored decision, or empty when this candle was already decided
   */
  public Optional<Decision> decide(Candle closed) {
    String symbol = closed.symbol();
    if (decisions.exists(symbol, closed.timeframe(), closed.openTime())) {
      log.info("{} {} already decided; ignoring repeated event", symbol, closed.openTime());
      return Optional.empty();
    }
    Draft draft = new Draft(closed);
    Instant closeTime = closed.openTime().plus(closed.timeframe().duration());
    Optional<String> closedMarket = marketHours.closedReason(symbol, closeTime);
    if (closedMarket.isPresent()) {
      return Optional.of(
          record(draft.skip(SkipReason.MARKET_CLOSED, closedMarket.get()), MarketNews.none()));
    }
    Optional<String> quiet = filters.quietReason(styles.styleOf(symbol), closeTime);
    if (quiet.isPresent()) {
      return Optional.of(
          record(draft.skip(SkipReason.MARKET_QUIET, quiet.get()), MarketNews.none()));
    }
    List<Candle> history =
        candles.findLatest(symbol, closed.timeframe(), closed.closeTime(), settings.lookbackBars());
    if (history.size() < indicators.settings().minBars()) {
      return Optional.of(
          record(
              draft.skip(
                  SkipReason.INSUFFICIENT_HISTORY,
                  "%d candles stored, %d needed"
                      .formatted(history.size(), indicators.settings().minBars())),
              MarketNews.none()));
    }

    IndicatorSeries series = indicators.calculate(history);
    draft.indicators = series.snapshotAt(series.lastIndex());
    RegimeAssessment regime = regimes.classify(series);
    draft.regime = regime;
    log.info("{} regime {}: {}", symbol, regime.regime(), regime.reason());
    draft.bigPicture = filters.bigPicture(symbol, closeTime).orElse(null);
    draft.priceAction =
        priceAction == null ? null : priceAction.read(symbol, history, closeTime).orElse(null);
    Optional<DetectedSetup> chart =
        Optional.ofNullable(draft.priceAction)
            .map(PriceActionSnapshot::setup)
            .map(DetectedSetup::of);
    chart.ifPresent(c -> log.info("{} price action: {} {}", symbol, c.direction(), c.reason()));
    boolean chaotic = regime.regime() == MarketRegime.CHAOTIC;
    if (chaotic && (chart.isEmpty() || !priceAction.settings().tradeChoppyMarkets())) {
      boolean adoptedInForce =
          styles.adoptedFor(symbol).filter(a -> a.timeframe() == closed.timeframe()).isPresent();
      Decision chaoticSkip =
          draft.skip(SkipReason.REGIME_CHAOTIC, "Regime chaotic: " + regime.reason());
      return Optional.of(
          adoptedInForce
              ? record(chaoticSkip, MarketNews.none())
              : ownReadOr(chaoticSkip, draft, history));
    }

    TradingStyle style = styles.styleOf(symbol);
    StyleProfile profile = styles.settings().profile(style);
    Instrument instrument;
    try {
      instrument = instruments.get(symbol);
    } catch (RuntimeException e) {
      log.warn("Instrument {} unavailable: {}", symbol, e.getMessage());
      return Optional.of(
          record(draft.skip(SkipReason.INSTRUMENT_UNAVAILABLE, e.getMessage()), MarketNews.none()));
    }
    Optional<StrategyInForce> inForce =
        styles.adoptedFor(symbol).filter(a -> a.timeframe() == closed.timeframe());
    PlaybookRegime slot = PlaybookRegime.ofLabel(regime.regime().name());
    Optional<AdoptedStrategy> adopted = inForce.flatMap(s -> s.forRegime(slot));
    if (chaotic && inForce.isPresent()) {
      return Optional.of(
          record(
              draft.skip(SkipReason.REGIME_CHAOTIC, "Regime chaotic: " + regime.reason()),
              MarketNews.none()));
    }
    if (inForce.isPresent() && adopted.isEmpty()) {
      String detail =
          "Your playbook has no strategy for %s markets, so it stands aside; AI not asked"
              .formatted(plainMarket(slot));
      log.info("{} {}", symbol, detail);
      return Optional.of(
          record(draft.skip(SkipReason.PLAYBOOK_STANDS_ASIDE, detail), MarketNews.none()));
    }
    Candidate candidate =
        adopted.isPresent()
            ? adoptedCandidate(adopted.get(), draft, history, instrument, profile)
            : chart.isPresent()
                ? chartCandidate(chart.get(), draft, instrument, profile)
                : styleCandidate(style, series, draft, instrument, profile);
    if (candidate.skipped() != null) {
      return Optional.of(
          adopted.isPresent()
              ? record(candidate.skipped(), MarketNews.none())
              : ownReadOr(candidate.skipped(), draft, history));
    }
    TradeSignal plan = candidate.plan();
    Optional<String> against =
        candidate.chart() != null
            ? filters.priceActionConflict(
                style, plan.direction(), draft.bigPicture, candidate.chart().reversal())
            : filters.bigPictureConflict(style, plan.direction(), draft.bigPicture);
    if (against.isPresent()) {
      log.info("{} {} candidate held back: {}", symbol, plan.direction(), against.get());
      Decision heldBack =
          draft.skip(SkipReason.BIG_PICTURE_DISAGREES, against.get() + "; AI not asked");
      return Optional.of(
          adopted.isPresent()
              ? record(heldBack, MarketNews.none())
              : ownReadOr(heldBack, draft, history));
    }

    draft.derivatives = context.derivatives(symbol).orElse(null);
    MarketNews news = context.news(symbol);
    List<Candle> recent =
        history.subList(Math.max(0, history.size() - settings.recentCandles()), history.size());
    // The AI may answer a code candidate with its own plan and trade type (ADR-0118), so it gets
    // the same limits and bigger charts as on its own read.
    boolean ownPlan = adopted.isEmpty() && plansCandidates(symbol);
    double atr = draft.indicators.atr14();
    String chartRead = draft.priceAction == null ? null : draft.priceAction.describe();
    SetupRequest request =
        new SetupRequest(
            symbol,
            closed.timeframe(),
            closed.openTime(),
            regime,
            draft.indicators,
            draft.derivatives,
            recent,
            news,
            new CodeCandidate(
                style.name(),
                plan.direction(),
                plan.setupType(),
                candidate.reason(),
                plan.levels().entry(),
                plan.levels().stop(),
                plan.levels().target1(),
                plan.levels().rewardToRisk()),
            withLevels(
                ownPlan
                    ? withBiggerCharts(
                        chartRead == null ? "" : chartRead, aiLed.biggerCharts(symbol, closeTime))
                    : chartRead,
                closed),
            ownPlan
                ? brief(symbol, closed.close(), atr, profile, closeTime, closed.timeframe())
                : null);
    request = request.withMarketInputs(marketInputs(symbol));

    JudgeResult result = judge.judge(request);
    draft.promptVersion = SetupPromptBuilder.PROMPT_VERSION;
    draft.closeBefore =
        history.size() > OI_PRICE_LOOKBACK
            ? history.get(history.size() - 1 - OI_PRICE_LOOKBACK).close()
            : null;
    if (!ownPlan) {
      return Optional.of(record(evaluate(draft, result, candidate.rules()), news));
    }
    Decision stored =
        record(
            evaluate(
                draft,
                result,
                judgement ->
                    confirmed(
                        judgement,
                        plan.direction(),
                        candidate,
                        closed,
                        instrument,
                        closeTime,
                        atr)),
            news);
    armMap(stored, result, draft, atr);
    return Optional.of(stored);
  }

  /** Whether the AI may plan the trade itself when it confirms a code candidate (ADR-0118). */
  private boolean plansCandidates(String symbol) {
    return aiLed != null
        && aiLed.settings().covers(symbol)
        && typedPlans != null
        && typedPlans.enabled();
  }

  /**
   * Checks a code candidate the AI answered (ADR-0118). When the AI agrees and gives its own stop,
   * targets and trade type, that plan is traded, checked like any of its own reads. Before, it was
   * thrown away and code's 5 minute scalp was traded instead. Without a plan of its own, code's
   * plan is used and still meets the top-down scalp check.
   */
  private Evaluation confirmed(
      SetupJudgement judgement,
      Direction expected,
      Candidate candidate,
      Candle closed,
      Instrument instrument,
      Instant closeTime,
      double atr) {
    if (judgement.trade() && judgement.plan() != null && judgement.direction() == expected) {
      return typedPlans.check(
          judgement, closed.close(), instrument, closeTime, closed.timeframe(), atr);
    }
    return typedPlans.finishCodePlan(
        candidate.rules().apply(judgement), closed.symbol(), closeTime, closed.timeframe(), atr);
  }

  /** Every answer updates the trade map: new ideas, cancels; the rest stay armed (ADR-0061). */
  private void armMap(Decision stored, JudgeResult result, Draft draft, double atr) {
    if (result instanceof JudgeResult.Judged j) {
      aiLed.arm(
          draft.closed.symbol(),
          stored.id(),
          j.judgement().readyTrades(),
          j.judgement().cancelReadyTrades(),
          atr,
          draft.closed.close().doubleValue(),
          stored.signal() == null ? null : stored.signal().direction());
    }
  }

  /**
   * The AI's own read on the entry chart (ADR-0039) when the instrument's style trades a bigger
   * candle size: for example the style trades 15 minute candles, but the AI reads every 5 minute
   * close in the market opens. Nothing is stored when no read is due, so the bigger size keeps its
   * own decisions.
   *
   * @param closed the closed entry-chart candle
   * @return the stored decision, or empty when no read was due
   */
  public Optional<Decision> ownReadOnly(Candle closed) {
    String symbol = closed.symbol();
    if (decisions.exists(symbol, closed.timeframe(), closed.openTime())) {
      return Optional.empty();
    }
    Instant closeTime = closed.openTime().plus(closed.timeframe().duration());
    if (marketHours.closedReason(symbol, closeTime).isPresent()) {
      return Optional.empty();
    }
    List<Candle> history =
        candles.findLatest(symbol, closed.timeframe(), closed.closeTime(), settings.lookbackBars());
    if (history.size() < indicators.settings().minBars()) {
      return Optional.empty();
    }
    Draft draft = new Draft(closed);
    IndicatorSeries series = indicators.calculate(history);
    draft.indicators = series.snapshotAt(series.lastIndex());
    if (aiLed.notNow(symbol, closeTime, range(closed), draft.indicators.atr14()).isPresent()) {
      return Optional.empty();
    }
    draft.regime = regimes.classify(series);
    draft.bigPicture = filters.bigPicture(symbol, closeTime).orElse(null);
    draft.priceAction =
        priceAction == null ? null : priceAction.read(symbol, history, closeTime).orElse(null);
    Decision skipped =
        draft.skip(
            SkipReason.NO_CODE_SETUP,
            "Own read on %s candles; the style's setups run on %s candles"
                .formatted(closed.timeframe().code(), styles.current(symbol).code()));
    return Optional.of(ownReadOr(skipped, draft, history));
  }

  /** High minus low of a candle. */
  private static double range(Candle c) {
    return c.high().subtract(c.low()).doubleValue();
  }

  /**
   * The AI's own read (ADR-0037) where code found nothing to ask about: when the instrument is
   * covered and a read is due, the AI sees the levels, candles, news and the trader's limits and
   * may plan its own trade, which {@link SetupEvaluator#evaluateAiPlan} checks. Otherwise the
   * code's skip is stored as before.
   *
   * @param skipped the decision code would store
   * @param draft the facts gathered so far
   * @param history the candles read for this close
   * @return the stored decision
   */
  private Decision ownReadOr(Decision skipped, Draft draft, List<Candle> history) {
    if (aiLed == null) {
      return record(skipped, MarketNews.none());
    }
    String symbol = draft.closed.symbol();
    Instant closeTime = draft.closed.openTime().plus(draft.closed.timeframe().duration());
    Optional<String> notNow =
        aiLed.notNow(symbol, closeTime, range(draft.closed), draft.indicators.atr14());
    if (notNow.isPresent()) {
      log.debug("{} AI's own read not now: {}", symbol, notNow.get());
      return record(skipped, MarketNews.none());
    }
    Instrument instrument;
    try {
      instrument = instruments.get(symbol);
    } catch (RuntimeException e) {
      log.warn("Instrument {} unavailable: {}", symbol, e.getMessage());
      return record(skipped, MarketNews.none());
    }
    StyleProfile profile = styles.profileOf(symbol);
    double atr = draft.indicators.atr14();
    log.info(
        "{} code found nothing to ask ({}); the AI reads the market itself",
        symbol,
        skipped.skipReason());
    draft.derivatives = context.derivatives(symbol).orElse(null);
    MarketNews news = context.news(symbol);
    List<Candle> recent =
        history.subList(Math.max(0, history.size() - settings.recentCandles()), history.size());
    String scan =
        skipped.skipDetail() == null ? "" : skipped.skipDetail().replace("; AI not asked", "");
    SetupRequest request =
        new SetupRequest(
            symbol,
            draft.closed.timeframe(),
            draft.closed.openTime(),
            draft.regime,
            draft.indicators,
            draft.derivatives,
            recent,
            news,
            null,
            withLevels(
                withBiggerCharts(
                    draft.priceAction == null ? "" : draft.priceAction.describe(),
                    aiLed.biggerCharts(symbol, closeTime)),
                draft.closed),
            brief(symbol, draft.closed.close(), atr, profile, closeTime, draft.closed.timeframe())
                + (scan.isBlank() ? "" : "- code's own scan of this candle: " + scan + "\n"));
    request = request.withMarketInputs(marketInputs(symbol));
    JudgeResult result = judge.judge(request);
    draft.promptVersion = SetupPromptBuilder.PROMPT_VERSION;
    draft.closeBefore =
        history.size() > OI_PRICE_LOOKBACK
            ? history.get(history.size() - 1 - OI_PRICE_LOOKBACK).close()
            : null;
    BigDecimal minFirst = aiLed.minFirstTarget(symbol, profile);
    Decision stored =
        record(
            evaluate(
                draft,
                result,
                judgement ->
                    typedPlans == null
                        ? evaluator.evaluateAiPlan(
                            judgement, draft.closed.close(), atr, instrument, profile, minFirst)
                        : typedPlans.check(
                            judgement,
                            draft.closed.close(),
                            instrument,
                            closeTime,
                            draft.closed.timeframe(),
                            atr)),
            news);
    armMap(stored, result, draft, atr);
    return stored;
  }

  /**
   * The AI's limits for its own read: one stop range per trade type when the AI picks the type
   * (ADR-0114), else the instrument's style alone.
   */
  private String brief(
      String symbol,
      BigDecimal entry,
      double atr,
      StyleProfile profile,
      Instant closeTime,
      Timeframe readFrame) {
    if (typedPlans == null || !typedPlans.enabled()) {
      return aiLed.brief(symbol, atr, profile, closeTime);
    }
    List<TradeTypes.Limits> offered = typedPlans.offered(symbol, closeTime, readFrame, atr);
    String scalpCharts =
        offered.stream().anyMatch(l -> l.style() == TradingStyle.SCALP)
            ? typedPlans.scalpCharts(symbol, closeTime)
            : "";
    return aiLed.brief(symbol, offered, closeTime, entry) + scalpCharts;
  }

  /** The entry chart's read followed by the bigger charts' reads (ADR-0039). */
  private static String withBiggerCharts(String entryChart, String bigger) {
    if (bigger == null || bigger.isBlank()) {
      return entryChart.isBlank() ? null : entryChart;
    }
    return (entryChart.isBlank() ? "" : entryChart.strip() + "\n") + bigger.strip();
  }

  /**
   * A price action candidate (ADR-0035): the chart's setup with its own stop and next level,
   * checked with the style's limits before any AI call.
   */
  private Candidate chartCandidate(
      DetectedSetup idea, Draft draft, Instrument instrument, StyleProfile profile) {
    String symbol = draft.closed.symbol();
    double atr = draft.indicators.atr14();
    Evaluation precheck =
        evaluator.evaluatePriceAction(
            asIfAgreed(idea.direction(), idea.setupType(), idea.reason(), profile),
            idea,
            draft.closed.close(),
            atr,
            instrument,
            profile);
    if (precheck instanceof Evaluation.Rejected r) {
      log.info("{} price action candidate rejected before AI: {}", symbol, r.detail());
      return Candidate.skip(draft.skip(r.reason(), idea.reason() + "; " + r.detail()));
    }
    return new Candidate(
        ((Evaluation.Accepted) precheck).signal(),
        idea.reason(),
        judgement ->
            evaluator.evaluatePriceAction(
                judgement, idea, draft.closed.close(), atr, instrument, profile),
        null,
        idea.priceAction());
  }

  /**
   * The trading style's own candidate: the setup detector's pullback, breakout or range edge,
   * checked with the style's rules before any AI call.
   */
  private Candidate styleCandidate(
      TradingStyle style,
      IndicatorSeries series,
      Draft draft,
      Instrument instrument,
      StyleProfile profile) {
    String symbol = draft.closed.symbol();
    IndicatorSnapshot previous =
        series.lastIndex() > 1 ? series.snapshotAt(series.lastIndex() - 1) : null;
    Optional<DetectedSetup> detected =
        detector.detect(draft.regime.regime(), draft.closed, draft.indicators, previous);
    if (detected.isEmpty()) {
      return Candidate.skip(
          draft.skip(
              SkipReason.NO_CODE_SETUP,
              "No %s setup on this candle (no pullback, breakout or range edge); AI not asked"
                  .formatted(style.name().toLowerCase(Locale.ROOT))));
    }
    Evaluation precheck = precheck(detected.get(), draft, instrument, profile);
    if (precheck instanceof Evaluation.Rejected r) {
      log.info("{} code candidate {} rejected before AI: {}", symbol, detected.get(), r.detail());
      return Candidate.skip(draft.skip(r.reason(), detected.get().reason() + "; " + r.detail()));
    }
    return new Candidate(
        ((Evaluation.Accepted) precheck).signal(),
        detected.get().reason(),
        judgement ->
            evaluator.evaluate(
                judgement,
                draft.regime.regime(),
                draft.indicators,
                draft.closed.close(),
                instrument,
                profile),
        null,
        null);
  }

  /**
   * An adopted strategy's candidate (ADR-0031): its family's entry rule, the same code the strategy
   * search tested, fires on this candle; the stop and target are its fixed points. No signal means
   * no AI call.
   */
  private Candidate adoptedCandidate(
      AdoptedStrategy strategy,
      Draft draft,
      List<Candle> history,
      Instrument instrument,
      StyleProfile profile) {
    String symbol = draft.closed.symbol();
    String name = describe(strategy);
    byte fired;
    try {
      Bars bars = Bars.of(symbol, draft.closed.timeframe(), history);
      byte[] signals =
          SetupRules.signals(strategy.family(), strategy.params(), new IndicatorCache(bars));
      fired = signals[signals.length - 1];
    } catch (IllegalArgumentException e) {
      log.warn("Adopted strategy {} for {} cannot run: {}", strategy.id(), symbol, e.getMessage());
      return Candidate.skip(
          draft.skip(SkipReason.NO_CODE_SETUP, name + " cannot run: " + e.getMessage()));
    }
    if (fired == 0) {
      return Candidate.skip(
          draft.skip(
              SkipReason.NO_CODE_SETUP,
              "No signal from the adopted strategy (%s) on this candle; AI not asked"
                  .formatted(name)));
    }
    Direction direction = fired > 0 ? Direction.LONG : Direction.SHORT;
    if (strategy.withTrendOnly() && !withTrend(direction, draft.regime.regime())) {
      return Candidate.skip(
          draft.skip(
              SkipReason.COUNTER_TREND,
              "The playbook's trend strategy (%s) signals %s against the %s; it only trades with"
                      .formatted(name, direction, plainRegime(draft.regime.regime()))
                  + " the trend. AI not asked"));
    }
    String reason = "Adopted strategy %s signals %s".formatted(name, direction);
    log.info("{} {}", symbol, reason);
    Evaluation precheck =
        evaluator.evaluateAdopted(
            asIfAgreed(direction, SetupEvaluator.setupTypeOf(strategy.family()), reason, profile),
            direction,
            draft.closed.close(),
            instrument,
            profile,
            strategy);
    if (precheck instanceof Evaluation.Rejected r) {
      log.info("{} adopted strategy signal rejected before AI: {}", symbol, r.detail());
      return Candidate.skip(draft.skip(r.reason(), reason + "; " + r.detail()));
    }
    return new Candidate(
        ((Evaluation.Accepted) precheck).signal(),
        reason,
        judgement ->
            evaluator.evaluateAdopted(
                judgement, direction, draft.closed.close(), instrument, profile, strategy),
        null,
        null);
  }

  /** {@code true} when a direction follows the trend label (a long in an uptrend). */
  private static boolean withTrend(Direction direction, MarketRegime regime) {
    return direction == Direction.LONG
        ? regime == MarketRegime.TRENDING_UP
        : regime == MarketRegime.TRENDING_DOWN;
  }

  /** A playbook slot in the trader's words. */
  private static String plainMarket(PlaybookRegime slot) {
    return slot == PlaybookRegime.TRENDING ? "trending" : "sideways";
  }

  /** A regime label in the trader's words. */
  private static String plainRegime(MarketRegime regime) {
    return switch (regime) {
      case TRENDING_UP -> "uptrend";
      case TRENDING_DOWN -> "downtrend";
      case RANGING -> "sideways market";
      case CHAOTIC -> "choppy market";
    };
  }

  /** A short plain description of an adopted strategy, for logs and skip details. */
  private static String describe(AdoptedStrategy s) {
    String market =
        s.regime() == null ? "" : "%s part of a playbook: ".formatted(plainMarket(s.regime()));
    return market
        + "%s %s on %s candles, stop %s / target %s points"
            .formatted(
                s.family().name().toLowerCase(Locale.ROOT).replace('_', ' '),
                s.params().values(),
                s.timeframe().code(),
                s.stopPoints().toPlainString(),
                s.targetPoints().toPlainString());
  }

  /** A candidate as if the AI agreed at the style's minimum conviction, for the pre-AI check. */
  private static SetupJudgement asIfAgreed(
      Direction direction, SetupType setupType, String reason, StyleProfile profile) {
    return new SetupJudgement(
        true, direction, setupType, profile.minConviction(), "-", reason, List.of(), null);
  }

  /**
   * Checks a code candidate with the style's rules before any AI call, as if the AI agreed at the
   * style's minimum conviction.
   */
  private Evaluation precheck(
      DetectedSetup setup, Draft draft, Instrument instrument, StyleProfile profile) {
    try {
      return evaluator.evaluate(
          asIfAgreed(setup.direction(), setup.setupType(), setup.reason(), profile),
          draft.regime.regime(),
          draft.indicators,
          draft.closed.close(),
          instrument,
          profile);
    } catch (IllegalArgumentException e) {
      return new Evaluation.Rejected(SkipReason.LOW_REWARD_TO_RISK, e.getMessage());
    }
  }

  /** Turns the AI result into a decision draft through the candidate's code rules. */
  private Decision evaluate(
      Draft draft, JudgeResult result, Function<SetupJudgement, Evaluation> rules) {
    return switch (result) {
      case JudgeResult.Unavailable u -> {
        draft.aiCall = u.call();
        yield draft.skip(SkipReason.AI_UNAVAILABLE, u.code() + ": " + u.detail());
      }
      case JudgeResult.Judged j -> {
        draft.aiCall = j.call();
        draft.judgement = j.judgement();
        // Every judged plan, code candidate or the AI's own, meets the buyers vs sellers check.
        Evaluation evaluation = flow.apply(draft.closed.symbol(), rules.apply(j.judgement()));
        yield switch (evaluation) {
          case Evaluation.Accepted a -> draft.signal(a.signal().withChecklist(score(draft, a)));
          case Evaluation.Rejected r -> draft.skip(r.reason(), r.detail());
        };
      }
    };
  }

  /** Scores an accepted plan against the pre-trade checklist. */
  private Checklist score(Draft draft, Evaluation.Accepted accepted) {
    TradeSignal s = accepted.signal();
    Checklist scored =
        checklist.score(
            new ChecklistInputs(
                s.direction(),
                draft.regime.regime(),
                s.levels().rewardToRisk(),
                s.conviction(),
                draft.indicators,
                draft.derivatives,
                draft.closed.close(),
                draft.closeBefore,
                nextHighImpactEvent()));
    log.info("{} checklist: {}", draft.closed.symbol(), scored.line());
    return scored;
  }

  /**
   * Title of the first high-impact event in the next two hours, or {@code null}. A calendar failure
   * counts as "no event known" and is logged, because the discipline layer re-checks the blackout
   * before any entry.
   */
  private String nextHighImpactEvent() {
    Instant now = clock.instant();
    try {
      return calendar.highImpactBetween(now, now.plus(EVENT_LOOKAHEAD)).stream()
          .findFirst()
          .map(EconomicEvent::title)
          .orElse(null);
    } catch (RuntimeException e) {
      log.warn("Event calendar unavailable for the checklist: {}", e.getMessage());
      return null;
    }
  }

  /**
   * Stores the decision with the news the AI saw, logs it and publishes the events.
   *
   * @param decision the decision
   * @param news news given to the AI; stored only when not empty
   */
  private Decision record(Decision decision, MarketNews news) {
    Decision stored = decisions.save(decision);
    if (news.hasAny()) {
      decisions.attachNews(stored.id(), news);
    }
    if (stored.outcome() == DecisionOutcome.SIGNAL) {
      TradeSignal s = stored.signal();
      log.info(
          "SIGNAL #{} {} {} {} conviction {}: entry {} stop {} targets {}/{}/{} R:R {} size {} score {}",
          stored.id(),
          stored.symbol(),
          s.direction(),
          s.setupType(),
          s.conviction(),
          s.levels().entry(),
          s.levels().stop(),
          s.levels().target1(),
          s.levels().target2(),
          s.levels().target3(),
          s.levels().rewardToRisk(),
          s.size().contracts(),
          s.checklist() == null ? "-" : s.checklist().score());
      events.publishEvent(new SignalCreatedEvent(stored));
    } else {
      log.info(
          "SKIPPED #{} {} {}: {} ({})",
          stored.id(),
          stored.symbol(),
          stored.candleOpenTime(),
          stored.skipReason(),
          stored.skipDetail());
    }
    events.publishEvent(new DecisionRecordedEvent(stored));
    return stored;
  }

  /**
   * What the AI is asked to confirm: a plan from code, why code proposed it, and the rules that
   * turn the AI's verdict into the final plan; or, instead, the decision to skip without asking.
   *
   * @param plan the plan as if the AI agreed
   * @param reason why code proposed it, shown to the AI
   * @param rules the code rules for the AI's verdict
   * @param skipped the skip decision when there is nothing to ask, else {@code null}
   * @param chart the price action setup behind the plan (ADR-0035), else {@code null}
   */
  private record Candidate(
      TradeSignal plan,
      String reason,
      Function<SetupJudgement, Evaluation> rules,
      Decision skipped,
      PriceActionSetup chart) {

    /** A candle with nothing to ask the AI. */
    static Candidate skip(Decision skipped) {
      return new Candidate(null, null, null, skipped, null);
    }
  }

  /** Collects facts as the pipeline goes, then becomes a {@link Decision} (Builder pattern). */
  private final class Draft {
    private final Candle closed;
    private RegimeAssessment regime;
    private IndicatorSnapshot indicators;
    private DerivativesStats derivatives;
    private SetupJudgement judgement;
    private AiCallInfo aiCall;
    private String promptVersion;
    private BigDecimal closeBefore;
    private BigPicture bigPicture;
    private PriceActionSnapshot priceAction;

    /** Starts a draft for one closed candle. */
    private Draft(Candle closed) {
      this.closed = closed;
    }

    /** Builds a skipped decision. */
    private Decision skip(SkipReason reason, String detail) {
      return build(DecisionOutcome.SKIPPED, reason, detail, null);
    }

    /** Builds a signal decision. */
    private Decision signal(TradeSignal signal) {
      return build(DecisionOutcome.SIGNAL, null, null, signal);
    }

    /** Assembles the record. */
    private Decision build(
        DecisionOutcome outcome, SkipReason reason, String detail, TradeSignal signal) {
      return new Decision(
          null,
          closed.symbol(),
          closed.timeframe(),
          closed.openTime(),
          clock.instant(),
          closed.close(),
          regime == null ? null : regime.regime(),
          regime == null ? null : regime.reason(),
          indicators,
          derivatives,
          outcome,
          reason,
          detail,
          judgement,
          aiCall,
          promptVersion,
          signal,
          bigPicture,
          priceAction);
    }
  }
}
