package ai.tradepilot.signal.live;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.CodeCandidate;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.basis.StrategyName;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.filter.EntryFilters;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.priceaction.PriceActionAnalyst;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Runs "Analyse now" (ADR-0029): the newest closed candle of the instrument's style goes through
 * the autopilot's own steps (market hours, busy hours, regime, big picture, code setup, style
 * levels; ADR-0033) and then the AI, with news and sentiment, judges it. Without a code candidate
 * the AI judges the chart freely, so the trader always gets an opinion. The answer is only shown,
 * never stored or traded.
 *
 * <p>Each answer is reused for {@link #REUSE_FOR} per instrument, so repeated clicks do not spend
 * the AI budget; the daily dollar cap applies as for every AI call.
 */
@Service
public class LiveAnalysisService {

  /** An answer younger than this is returned again instead of asking the AI. */
  static final Duration REUSE_FOR = Duration.ofSeconds(60);

  private static final Logger log = LoggerFactory.getLogger(LiveAnalysisService.class);

  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;
  private final MarketContextService context;
  private final SetupJudge judge;
  private final SetupEvaluator evaluator;
  private final SetupDetector detector;
  private final InstrumentCatalog instruments;
  private final TradingStyleService styles;
  private final MarketHours marketHours;
  private final EntryFilters filters;
  private final PriceActionAnalyst priceAction;
  private final SignalSettings settings;
  private final Clock clock;
  private final InFlightAnalysis pending = new InFlightAnalysis();
  private final Map<String, LiveAnalysis> recent = new ConcurrentHashMap<>();
  private TradeTypeSettings tradeTypes = TradeTypeSettings.defaults();

  /**
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param context funding, open interest, news and sentiment
   * @param judge AI setup judge
   * @param evaluator code rules
   * @param detector code setup detector
   * @param instruments contract specifications
   * @param styles each instrument's trading style
   * @param marketHours weekly market closures
   * @param filters busy hours and the big-picture check
   * @param priceAction price action analyst (ADR-0035)
   * @param settings signal settings
   * @param clock time source
   */
  public LiveAnalysisService(
      CandleRepository candles,
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      MarketContextService context,
      SetupJudge judge,
      SetupEvaluator evaluator,
      SetupDetector detector,
      InstrumentCatalog instruments,
      TradingStyleService styles,
      MarketHours marketHours,
      EntryFilters filters,
      PriceActionAnalyst priceAction,
      SignalSettings settings,
      Clock clock) {
    this.candles = candles;
    this.indicators = indicators;
    this.regimes = regimes;
    this.context = context;
    this.judge = judge;
    this.evaluator = evaluator;
    this.detector = detector;
    this.instruments = instruments;
    this.styles = styles;
    this.marketHours = marketHours;
    this.filters = filters;
    this.priceAction = priceAction;
    this.settings = settings;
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
   * Analyses one instrument now.
   *
   * @param symbol a followed instrument
   * @return the analysis
   * @throws IllegalArgumentException for an unknown instrument
   * @throws IllegalStateException when too few candles are stored
   */
  public LiveAnalysis analyse(String symbol) {
    return pending.run(symbol, () -> cachedOrCompute(symbol));
  }

  private LiveAnalysis cachedOrCompute(String symbol) {
    Instant now = clock.instant();
    LiveAnalysis cached = recent.get(symbol);
    if (cached != null && Duration.between(cached.analysedAt(), now).compareTo(REUSE_FOR) < 0) {
      log.debug("Analyse now {}: reusing the answer from {}", symbol, cached.analysedAt());
      return cached;
    }
    LiveAnalysis fresh = compute(symbol, now);
    recent.put(symbol, fresh);
    log.info(
        "Analyse now {} ({}): {} {} - {}",
        symbol,
        fresh.style(),
        fresh.verdict(),
        fresh.direction() == null ? "" : fresh.direction(),
        fresh.reason());
    return fresh;
  }

  /** Runs the steps; see {@link #analyse}. */
  private LiveAnalysis compute(String symbol, Instant now) {
    Instrument instrument = instruments.get(symbol);
    TradingStyle style = tradeTypes.inPlaceOf(symbol, styles.styleOf(symbol));
    StyleProfile profile = styles.settings().profile(style);
    Timeframe size = profile.candleSize();
    List<Candle> history = candles.findLatest(symbol, size, now, settings.lookbackBars());
    if (history.size() < indicators.settings().minBars()) {
      throw new IllegalStateException(
          "Only %d %s candles stored for %s; %d needed. Wait for the history to load."
              .formatted(history.size(), size.code(), symbol, indicators.settings().minBars()));
    }
    Candle last = history.getLast();
    IndicatorSeries series = indicators.calculate(history);
    IndicatorSnapshot snap = series.snapshotAt(series.lastIndex());
    IndicatorSnapshot prev = series.snapshotAt(series.lastIndex() - 1);
    RegimeAssessment regime = regimes.classify(series);
    Result r = new Result(symbol, style, size, last.openTime(), now, regime);
    r.bigPicture = filters.bigPicture(symbol, now).orElse(null);
    r.priceAction = priceAction.read(symbol, history, now).orElse(null);
    Optional<DetectedSetup> chart =
        Optional.ofNullable(r.priceAction).map(PriceActionSnapshot::setup).map(DetectedSetup::of);

    Optional<String> closed = marketHours.closedReason(symbol, now);
    if (closed.isPresent()) {
      return r.stayOut(closed.get());
    }
    Optional<String> quiet = filters.quietReason(style, now);
    if (quiet.isPresent()) {
      return r.stayOut(quiet.get());
    }
    boolean chartTrades = chart.isPresent() && priceAction.settings().tradeChoppyMarkets();
    if (regime.regime() == MarketRegime.CHAOTIC && !chartTrades) {
      return r.stayOut("The market is too wild right now: " + regime.reason());
    }

    Optional<DetectedSetup> detected =
        chart.isPresent() ? chart : detector.detect(regime.regime(), last, snap, prev);
    CodeCandidate candidate = null;
    String ruleProblem = null;
    Optional<String> against = detected.flatMap(d -> conflict(style, d, d.direction(), r));
    if (against.isPresent()) {
      // The autopilot would not take this setup; the AI still judges the chart freely.
      ruleProblem = against.get();
      detected = Optional.empty();
    }
    if (detected.isPresent()) {
      DetectedSetup d = detected.get();
      r.setup = d;
      SetupJudgement asIfAgreed =
          new SetupJudgement(
              true,
              d.direction(),
              d.setupType(),
              profile.minConviction(),
              "-",
              d.reason(),
              List.of(),
              null);
      Evaluation pre =
          d.priceAction() != null
              ? evaluator.evaluatePriceAction(
                  asIfAgreed, d, last.close(), snap.atr14(), instrument, profile)
              : evaluator.evaluate(
                  asIfAgreed, regime.regime(), snap, last.close(), instrument, profile);
      switch (pre) {
        case Evaluation.Accepted a -> {
          r.levels = a.signal().levels();
          candidate =
              new CodeCandidate(
                  style.name(),
                  d.direction(),
                  d.setupType(),
                  d.reason(),
                  r.levels.entry(),
                  r.levels.stop(),
                  r.levels.target1(),
                  r.levels.rewardToRisk());
        }
        case Evaluation.Rejected rej -> ruleProblem = rej.detail();
      }
    }

    List<Candle> recentCandles =
        history.subList(Math.max(0, history.size() - settings.recentCandles()), history.size());
    JudgeResult result =
        judge.judge(
            new SetupRequest(
                    symbol,
                    size,
                    last.openTime(),
                    regime,
                    snap,
                    context.derivatives(symbol).orElse(null),
                    recentCandles,
                    context.news(symbol),
                    candidate,
                    r.priceAction == null ? null : r.priceAction.describe())
                .withMarketInputs(context.marketInputs(symbol)));
    return switch (result) {
      case JudgeResult.Unavailable u -> {
        r.aiUnavailable = u.detail();
        yield r.levels != null
            ? r.watch("Code found a setup but the AI could not check it: " + u.detail())
            : r.stayOut(ruleProblem != null ? ruleProblem : "No setup on the latest candle.");
      }
      case JudgeResult.Judged j ->
          judged(r, j.judgement(), regime, snap, last, instrument, profile);
    };
  }

  /** Turns the AI's verdict into the final plan through the style's rules. */
  private LiveAnalysis judged(
      Result r,
      SetupJudgement ai,
      RegimeAssessment regime,
      IndicatorSnapshot snap,
      Candle last,
      Instrument instrument,
      StyleProfile profile) {
    r.ai = ai;
    if (!ai.trade()) {
      return r.levels != null ? r.watch("The AI holds back: " + plain(ai)) : r.stayOut(plain(ai));
    }
    Optional<String> against = conflict(r.style, r.setup, ai.direction(), r);
    if (against.isPresent()) {
      r.direction = ai.direction().name();
      return r.watch("The AI likes it, but " + lowerFirst(against.get()));
    }
    boolean chartPlan =
        r.setup != null && r.setup.priceAction() != null && r.setup.direction() == ai.direction();
    Evaluation e =
        chartPlan
            ? evaluator.evaluatePriceAction(
                ai, r.setup, last.close(), snap.atr14(), instrument, profile)
            : evaluator.evaluate(ai, regime.regime(), snap, last.close(), instrument, profile);
    return switch (e) {
      case Evaluation.Accepted a -> {
        r.levels = a.signal().levels();
        r.direction = ai.direction().name();
        yield r.trade(plain(ai));
      }
      case Evaluation.Rejected rej -> {
        r.direction = ai.direction().name();
        try {
          r.levels =
              new ai.tradepilot.signal.levels.LevelCalculator(settings.withStyle(profile))
                  .calculate(
                      ai.direction(),
                      last.close(),
                      snap,
                      instrument.tickSize(),
                      profile.targetPointsOf(instrument.symbol()));
        } catch (IllegalArgumentException ex) {
          r.levels = null;
        }
        yield r.watch("The AI likes it, but a rule says no: " + rej.detail());
      }
    };
  }

  /**
   * The big-picture check for a direction: the lighter price action rule when the setup behind it
   * is a price action setup in that direction (ADR-0035), else the scalp rule (ADR-0033).
   */
  private Optional<String> conflict(
      TradingStyle style, DetectedSetup setup, Direction direction, Result r) {
    if (setup != null && setup.priceAction() != null && setup.direction() == direction) {
      return filters.priceActionConflict(
          style, direction, r.bigPicture, setup.priceAction().reversal());
    }
    return filters.bigPictureConflict(style, direction, r.bigPicture);
  }

  /** The text with its first letter in lower case, to follow "but". */
  private static String lowerFirst(String text) {
    return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
  }

  /** The AI's plain summary, or its reasoning for older prompts. */
  private static String plain(SetupJudgement ai) {
    return ai.summary() != null ? ai.summary() : ai.reasoning();
  }

  /** Collects the answer while the steps run (Builder pattern). */
  private static final class Result {
    private final String symbol;
    private final TradingStyle style;
    private final Timeframe size;
    private final Instant candleOpenTime;
    private final Instant now;
    private final RegimeAssessment regime;
    private DetectedSetup setup;
    private TradeLevels levels;
    private String direction;
    private SetupJudgement ai;
    private String aiUnavailable;
    private BigPicture bigPicture;
    private PriceActionSnapshot priceAction;

    /** Starts an answer. */
    Result(
        String symbol,
        TradingStyle style,
        Timeframe size,
        Instant candleOpenTime,
        Instant now,
        RegimeAssessment regime) {
      this.symbol = symbol;
      this.style = style;
      this.size = size;
      this.candleOpenTime = candleOpenTime;
      this.now = now;
      this.regime = regime;
    }

    LiveAnalysis trade(String reason) {
      return build("TRADE", reason);
    }

    LiveAnalysis watch(String reason) {
      if (direction == null && setup != null) {
        direction = setup.direction().name();
      }
      return build("WATCH", reason);
    }

    LiveAnalysis stayOut(String reason) {
      levels = null;
      direction = null;
      return build("STAY_OUT", reason);
    }

    private LiveAnalysis build(String verdict, String reason) {
      return new LiveAnalysis(
          symbol,
          style.name(),
          size.code(),
          candleOpenTime,
          now,
          regime.regime().name(),
          regime.reason(),
          verdict,
          reason,
          setup == null ? null : setup.setupType().name(),
          setup == null ? null : setup.reason(),
          direction,
          levels,
          ai,
          aiUnavailable,
          bigPicture,
          priceAction,
          setup == null || direction == null ? null : StrategyName.of(setup.setupType()));
    }
  }
}
