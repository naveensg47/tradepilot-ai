package ai.tradepilot.backtest;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.judge.claude.SetupPromptBuilder;
import ai.tradepilot.backtest.engine.BacktestEngine;
import ai.tradepilot.backtest.engine.BacktestInput;
import ai.tradepilot.backtest.engine.BacktestResult;
import ai.tradepilot.backtest.engine.FeeModel;
import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.backtest.strategy.StrategyVersion;
import ai.tradepilot.backtest.strategy.StrategyVersionRepository;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.risk.discipline.DisciplineProperties;
import ai.tradepilot.risk.discipline.DisciplineSettingsService;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.targetcheck.PastSignal;
import ai.tradepilot.signal.targetcheck.PastSignalReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs a backtest for a trader and stores it (ADR-0027): resolves the rules in force (the account's
 * discipline limits, the signal and trade-manager settings, plus any "what if" changes), finds or
 * creates their strategy version, loads candles, signals and events, runs {@link BacktestEngine},
 * and saves the result.
 *
 * <p>Runs are one at a time (a replay takes about a second of CPU), and the request waits for the
 * answer rather than polling a job, which keeps Phase 3a simple.
 */
@Service
public class BacktestService {

  private static final Logger log = LoggerFactory.getLogger(BacktestService.class);

  /** Smallest and largest opening balance accepted. */
  static final BigDecimal MIN_EQUITY = BigDecimal.valueOf(100);

  static final BigDecimal MAX_EQUITY = BigDecimal.valueOf(10_000_000);

  private final AtomicBoolean running = new AtomicBoolean();

  private final BacktestEngine engine;
  private final BacktestRunRepository runs;
  private final StrategyVersionRepository versions;
  private final CandleRepository candles;
  private final InstrumentCatalog instruments;
  private final MarketDataProperties marketData;
  private final IndicatorCalculator indicators;
  private final TradingStyleService styles;
  private final MarketHours marketHours;
  private final PastSignalReader signals;
  private final EventCalendar calendar;
  private final DisciplineSettingsService discipline;
  private final DisciplineProperties disciplineProperties;
  private final SignalSettings signalSettings;
  private final TradeManagerSettings managerSettings;
  private final BacktestSettings settings;
  private final Clock clock;

  /**
   * @param engine the replay
   * @param runs stored runs
   * @param versions strategy versions
   * @param candles stored candles
   * @param instruments tick sizes and contract values
   * @param marketData followed instruments and stored candle sizes
   * @param indicators indicator warm-up length
   * @param styles each instrument's trading style
   * @param marketHours weekly market closures (gold weekend pause)
   * @param signals the AI's recorded signals
   * @param calendar high-impact events
   * @param discipline the account's discipline limits
   * @param disciplineProperties daily reset zone
   * @param signalSettings live signal rules
   * @param managerSettings live trade-manager rules
   * @param settings fees and limits
   * @param clock time source
   */
  public BacktestService(
      BacktestEngine engine,
      BacktestRunRepository runs,
      StrategyVersionRepository versions,
      CandleRepository candles,
      InstrumentCatalog instruments,
      MarketDataProperties marketData,
      IndicatorCalculator indicators,
      TradingStyleService styles,
      MarketHours marketHours,
      PastSignalReader signals,
      EventCalendar calendar,
      DisciplineSettingsService discipline,
      DisciplineProperties disciplineProperties,
      SignalSettings signalSettings,
      TradeManagerSettings managerSettings,
      BacktestSettings settings,
      Clock clock) {
    this.engine = engine;
    this.runs = runs;
    this.versions = versions;
    this.candles = candles;
    this.instruments = instruments;
    this.marketData = marketData;
    this.indicators = indicators;
    this.styles = styles;
    this.marketHours = marketHours;
    this.signals = signals;
    this.calendar = calendar;
    this.discipline = discipline;
    this.disciplineProperties = disciplineProperties;
    this.signalSettings = signalSettings;
    this.managerSettings = managerSettings;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * The rules a backtest would use now for one instrument, without running one.
   *
   * @param userId account owner
   * @param symbol instrument symbol
   * @param style the style to test, or {@code null} for the instrument's current style
   * @return the live rules
   */
  public StrategyConfig liveStrategy(UUID userId, String symbol, TradingStyle style) {
    TradingStyle chosen = style != null ? style : styles.styleOf(symbol);
    StyleProfile profile = styles.settings().profile(chosen);
    return StrategyConfig.of(
        SetupPromptBuilder.PROMPT_VERSION,
        signalSettings.withStyle(profile),
        managerSettings,
        discipline.view(userId).settings(),
        chosen.name(),
        profile.targetPointsOf(symbol));
  }

  /**
   * Runs and stores one backtest.
   *
   * @param userId account owner
   * @param request what to test
   * @return the stored run with its result
   * @throws IllegalArgumentException for an invalid request (unknown instrument, range, values)
   * @throws IllegalStateException when too few candles are stored for the range
   * @throws BacktestBusyException when another backtest is running
   */
  public BacktestRun run(UUID userId, BacktestRequest request) {
    String symbol = request.symbol();
    if (symbol == null || !marketData.symbols().contains(symbol)) {
      throw new IllegalArgumentException("Unknown instrument: " + symbol);
    }
    TradingStyle style =
        request.style() == null || request.style().isBlank()
            ? styles.styleOf(symbol)
            : TradingStyle.parse(request.style());
    Timeframe timeframe = timeframe(style, request.timeframe());
    int days = request.days() == null ? settings.defaultDays() : request.days();
    if (days < 1 || days > settings.maxDays()) {
      throw new IllegalArgumentException("days must be between 1 and " + settings.maxDays());
    }
    BigDecimal equity =
        request.startingEquity() == null
            ? signalSettings.referenceEquity()
            : request.startingEquity();
    if (equity.compareTo(MIN_EQUITY) < 0 || equity.compareTo(MAX_EQUITY) > 0) {
      throw new IllegalArgumentException("startingEquity must be between 100 and 10000000");
    }
    BacktestSource source = request.source() == null ? BacktestSource.CODE_RULES : request.source();
    StrategyConfig strategy = liveStrategy(userId, symbol, style).with(request.overrides());

    if (!running.compareAndSet(false, true)) {
      throw new BacktestBusyException();
    }
    try {
      return runLocked(userId, request, symbol, timeframe, days, equity, source, strategy);
    } finally {
      running.set(false);
    }
  }

  /**
   * One stored run.
   *
   * @param userId owner
   * @param id run id
   * @return the run, or empty
   */
  public Optional<BacktestRun> find(UUID userId, long id) {
    return runs.find(userId, id);
  }

  /**
   * The newest runs, summaries only.
   *
   * @param userId owner
   * @param limit maximum rows
   * @return runs, newest first
   */
  public List<BacktestRun> recent(UUID userId, int limit) {
    return runs.recent(userId, limit);
  }

  /**
   * One strategy version.
   *
   * @param id version id
   * @return the version, or empty
   */
  public Optional<StrategyVersion> version(long id) {
    return versions.find(id);
  }

  /**
   * Every strategy version, newest first.
   *
   * @return versions
   */
  public List<StrategyVersion> versions() {
    return versions.all();
  }

  /** Loads the inputs, replays and saves; called while holding the one-at-a-time flag. */
  private BacktestRun runLocked(
      UUID userId,
      BacktestRequest request,
      String symbol,
      Timeframe timeframe,
      int days,
      BigDecimal equity,
      BacktestSource source,
      StrategyConfig strategy) {
    long started = System.nanoTime();
    Instant now = clock.instant().truncatedTo(ChronoUnit.MINUTES);
    Instant from = now.minus(Duration.ofDays(days));
    int warmUp = indicators.settings().minBars();
    List<Candle> signalCandles =
        candles.findRange(
            symbol, timeframe, from.minus(timeframe.duration().multipliedBy(warmUp)), now);
    if (signalCandles.size() < warmUp + 1) {
      throw new IllegalStateException(
          "Only %d %s candles are stored for %s; a backtest needs at least %d. Wait for the"
                  .formatted(signalCandles.size(), timeframe.code(), symbol, warmUp + 1)
              + " history to load, or choose a shorter range.");
    }
    Instant firstUsable = signalCandles.get(warmUp - 1).openTime().plus(timeframe.duration());
    if (firstUsable.isAfter(from)) {
      log.info(
          "Backtest {} {}: history starts later than asked, replay begins {}",
          symbol,
          timeframe.code(),
          firstUsable);
      from = firstUsable;
    }
    Timeframe finest = marketData.resolvedTimeframes().getFirst();
    List<Candle> replay = candles.findRange(symbol, finest, from, now);

    Map<Instant, Direction> recorded = new HashMap<>();
    if (source == BacktestSource.RECORDED_AI) {
      for (PastSignal s : signals.find(symbol, from, now)) {
        if (s.timeframe() == timeframe) {
          recorded.put(s.candleOpenTime(), s.direction());
        }
      }
    }
    List<Instant> events =
        calendar
            .highImpactBetween(from.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(1)))
            .stream()
            .map(EconomicEvent::eventTime)
            .toList();
    StrategyVersion version = versions.findOrCreate(strategy);
    FeeModel fees =
        new FeeModel(
            settings.makerFeePct(),
            settings.takerFeePct(),
            settings.feeTaxPct(),
            settings.slippageTicks());

    BacktestResult result =
        engine.run(
            new BacktestInput(
                instruments.get(symbol),
                timeframe,
                signalCandles,
                replay,
                from,
                now,
                equity,
                strategy,
                source,
                recorded,
                events,
                fees,
                disciplineProperties.resetZone(),
                at -> marketHours.closedReason(symbol, at).isPresent()));
    long ms = (System.nanoTime() - started) / 1_000_000;
    BacktestRun saved =
        runs.save(
            new BacktestRun(
                null,
                userId,
                version.id(),
                symbol,
                timeframe,
                source,
                from,
                now,
                equity,
                request.overrides() != null && request.overrides().any()
                    ? request.overrides()
                    : null,
                result.metrics(),
                result,
                ms,
                clock.instant()));
    int pruned = runs.prune(userId, settings.keepRuns());
    log.info(
        "Backtest {} saved: {} {} {} days, strategy {}, {} trade(s), net {}, {} ms{}",
        saved.id(),
        symbol,
        timeframe.code(),
        days,
        version.fingerprint(),
        result.metrics().trades(),
        result.metrics().netPnl().toPlainString(),
        ms,
        pruned > 0 ? ", pruned " + pruned + " old run(s)" : "");
    return saved;
  }

  /** The requested signal candle size, or the style's own. */
  private Timeframe timeframe(TradingStyle style, String code) {
    if (code == null || code.isBlank()) {
      return styles.settings().profile(style).candleSize();
    }
    Timeframe tf;
    try {
      tf = Timeframe.fromCode(code);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("timeframe must be a stored candle size, e.g. 5m or 15m");
    }
    if (!marketData.stores(tf)) {
      throw new IllegalArgumentException(tf.code() + " candles are not stored");
    }
    return tf;
  }
}
