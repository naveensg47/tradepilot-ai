package ai.tradepilot.backtest.research.search;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.BacktestSettings;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.FundingRates;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.history.HistoryBackfill;
import ai.tradepilot.backtest.research.history.HistoryCoverage;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.risk.discipline.DisciplineProperties;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DisciplineSettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Starts strategy searches in the background, one at a time, and stores what they find (Phase 3c,
 * ADR-0030).
 *
 * <p>A search first tops up the research history (one to two years of real-market candles; the
 * first time this downloads a few hundred pages and takes a few minutes), then runs {@link
 * StrategySearch} with the account's own discipline limits and the backtest's fees. Every candle is
 * first labelled with the live regime classifier, so the search can build regime playbooks
 * (ADR-0032). It never calls the AI and never changes a live setting.
 */
@Service
public class StrategySearchService implements DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(StrategySearchService.class);

  /** Symbol prefix of an instrument's funding-rate history in the research history (ADR-0067). */
  static final String FUNDING_PREFIX = "FUNDING:";

  /** Least time between two progress writes. */
  private static final long PROGRESS_EVERY_MS = 1000;

  private final AtomicBoolean running = new AtomicBoolean();
  private final ExecutorService executor =
      Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "strategy-search");
        t.setDaemon(true);
        return t;
      });

  private final StrategySearchRepository searches;
  private final ResearchCandleRepository candles;
  private final HistoryBackfill backfill;
  private final InstrumentCatalog instruments;
  private final MarketDataProperties marketData;
  private final DisciplineSettingsService discipline;
  private final DisciplineProperties disciplineProperties;
  private final BacktestSettings fees;
  private final ResearchSettings settings;
  private final RegimeLabeller regimes;
  private final Clock clock;

  /**
   * @param searches stored searches
   * @param candles research candles
   * @param backfill research history loader
   * @param instruments tick sizes
   * @param marketData followed instruments
   * @param discipline the account's discipline limits
   * @param disciplineProperties daily reset zone
   * @param fees fee and slippage settings shared with backtests
   * @param settings search settings
   * @param regimes labels each candle with the live regime classifier (ADR-0032)
   * @param clock time source
   */
  public StrategySearchService(
      StrategySearchRepository searches,
      ResearchCandleRepository candles,
      HistoryBackfill backfill,
      InstrumentCatalog instruments,
      MarketDataProperties marketData,
      DisciplineSettingsService discipline,
      DisciplineProperties disciplineProperties,
      BacktestSettings fees,
      ResearchSettings settings,
      RegimeLabeller regimes,
      Clock clock) {
    this.searches = searches;
    this.candles = candles;
    this.backfill = backfill;
    this.instruments = instruments;
    this.marketData = marketData;
    this.discipline = discipline;
    this.disciplineProperties = disciplineProperties;
    this.fees = fees;
    this.settings = settings;
    this.regimes = regimes;
    this.clock = clock;
  }

  /** Marks searches a restart interrupted as failed, so none looks stuck forever. */
  @EventListener(ApplicationReadyEvent.class)
  public void failInterruptedSearches() {
    int n = searches.failRunning(clock.instant());
    if (n > 0) {
      log.warn("Marked {} strategy search(es) interrupted by the restart as failed", n);
    }
  }

  /**
   * Validates a request and starts the search in the background.
   *
   * @param userId account owner
   * @param request what to search
   * @return the new search, running
   * @throws IllegalArgumentException for an unknown instrument or a bad number of years
   * @throws SearchBusyException when a search is already running
   */
  public StrategySearchRun start(UUID userId, SearchRequest request) {
    SearchRequest resolved = resolve(request);
    if (!running.compareAndSet(false, true)) {
      throw new SearchBusyException();
    }
    long id;
    try {
      id = searches.create(userId, resolved, clock.instant());
      executor.submit(() -> runSafely(userId, id, resolved));
    } catch (RuntimeException e) {
      running.set(false);
      throw e;
    }
    log.info(
        "Strategy search {} started: {} over {} year(s), styles {}",
        id,
        resolved.symbols(),
        resolved.years(),
        resolved.styles());
    return searches.find(userId, id).orElseThrow();
  }

  /**
   * One search with its result.
   *
   * @param userId owner
   * @param id search id
   * @return the search, or empty
   */
  public Optional<StrategySearchRun> find(UUID userId, long id) {
    return searches.find(userId, id);
  }

  /**
   * The newest searches, without results.
   *
   * @param userId owner
   * @param limit maximum rows
   * @return searches
   */
  public List<StrategySearchRun> recent(UUID userId, int limit) {
    return searches.recent(userId, limit);
  }

  /**
   * Research history stored now, per instrument and candle size.
   *
   * @return coverage
   */
  public List<HistoryCoverage> coverage() {
    List<HistoryCoverage> out = new ArrayList<>();
    for (String symbol : marketData.symbols()) {
      for (Timeframe tf : settings.timeframes()) {
        out.add(candles.coverage(symbol, tf));
      }
    }
    return out;
  }

  /** Stops the worker thread on shutdown. */
  @Override
  public void destroy() {
    executor.shutdownNow();
  }

  /** Fills in defaults and checks the request. */
  SearchRequest resolve(SearchRequest request) {
    SearchRequest r = request == null ? new SearchRequest(null, null, null) : request;
    List<String> symbols =
        r.symbols() == null || r.symbols().isEmpty()
            ? marketData.symbols()
            : r.symbols().stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).distinct().toList();
    for (String s : symbols) {
      if (!marketData.symbols().contains(s)) {
        throw new IllegalArgumentException("Unknown instrument: " + s);
      }
    }
    int years = r.years() == null ? settings.maxYears() : r.years();
    if (years < 1 || years > settings.maxYears()) {
      throw new IllegalArgumentException("years must be between 1 and " + settings.maxYears());
    }
    List<TradingStyle> styles =
        r.styles() == null || r.styles().isEmpty()
            ? List.of(TradingStyle.values())
            : r.styles().stream().distinct().sorted().toList();
    return new SearchRequest(symbols, years, styles);
  }

  /** Runs a search and records the outcome; never throws. */
  private void runSafely(UUID userId, long id, SearchRequest request) {
    try {
      SearchResult result = run(userId, id, request);
      searches.finish(id, result, clock.instant());
      int pruned = searches.prune(userId, settings.keepSearches());
      log.info(
          "Strategy search {} done in {} ms: {} tried, {} kept, {} playbook(s){}",
          id,
          result.durationMs(),
          result.tested(),
          result.candidates().size(),
          result.playbooks().size(),
          pruned > 0 ? ", pruned " + pruned + " old search(es)" : "");
    } catch (RuntimeException e) {
      log.error("Strategy search {} failed", id, e);
      searches.fail(id, plainError(e), clock.instant());
    } finally {
      running.set(false);
    }
  }

  /** The search: history, candles, rules, then {@link StrategySearch}. */
  private SearchResult run(UUID userId, long id, SearchRequest request) {
    long started = System.nanoTime();
    Consumer<String> progress = throttled(id);
    int days = request.years() * 365;
    List<Timeframe> timeframes = timeframesFor(request.styles());
    Instant now = clock.instant();

    List<HistoryCoverage> coverage = new ArrayList<>();
    for (String symbol : request.symbols()) {
      for (Timeframe tf : timeframes) {
        coverage.add(backfill.ensure(symbol, tf, days, StrategySearch.WARM_UP, progress));
      }
    }

    DisciplineSettings limits = discipline.view(userId).settings();
    double riskPct = limits.riskPct().doubleValue();
    List<StrategySearch.SymbolInput> inputs = new ArrayList<>();
    for (String symbol : request.symbols()) {
      progress.accept("Reading " + symbol + " candles");
      Map<Timeframe, Bars> bars = new EnumMap<>(Timeframe.class);
      Map<Timeframe, byte[]> labels = new EnumMap<>(Timeframe.class);
      for (Timeframe tf : timeframes) {
        Instant from =
            now.minus(days, ChronoUnit.DAYS)
                .minus(tf.duration().multipliedBy(StrategySearch.WARM_UP));
        List<Candle> history = candles.findRange(symbol, tf, from, now);
        bars.put(tf, Bars.of(symbol, tf, history));
        progress.accept("Labelling " + symbol + " " + tf.code() + " markets");
        labels.put(tf, regimes.label(tf, history));
      }
      inputs.add(
          new StrategySearch.SymbolInput(
              symbol,
              bars,
              costs(instruments.get(symbol), funding(symbol, days, progress)),
              rules(symbol, limits),
              labels));
    }
    StrategySearch.Outcome outcome =
        new StrategySearch(settings).run(inputs, request.styles(), riskPct, progress);
    return new SearchResult(
        coverage,
        outcome.windows(),
        outcome.tested(),
        outcome.candidates(),
        (System.nanoTime() - started) / 1_000_000,
        outcome.playbooks());
  }

  /** Candle sizes the chosen styles use. */
  private List<Timeframe> timeframesFor(List<TradingStyle> styles) {
    return styles.stream()
        .map(settings.styles()::get)
        .filter(java.util.Objects::nonNull)
        .flatMap(g -> g.resolvedTimeframes().stream())
        .distinct()
        .sorted()
        .toList();
  }

  /**
   * The instrument's costs (ADR-0067): its own fee rates where configured (else the backtest's),
   * tax, slippage, spread, fast-market stop slippage, the target fill rule and funding.
   *
   * @param instrument the instrument, for its tick size
   * @param funding its funding
   * @return costs
   */
  CostModel costs(Instrument instrument, FundingRates funding) {
    ResearchSettings.SymbolCosts c = settings.costsFor(instrument.symbol());
    double tick = instrument.tickSize().doubleValue();
    return new CostModel(
        fraction(c.makerFeePct() != null ? c.makerFeePct() : fees.makerFeePct()),
        fraction(c.takerFeePct() != null ? c.takerFeePct() : fees.takerFeePct()),
        fraction(fees.feeTaxPct()),
        tick * fees.slippageTicks(),
        c.spreadPoints().doubleValue(),
        c.stopSlipAtr(),
        tick * c.targetThroughTicks(),
        funding);
  }

  /**
   * The instrument's real funding history from the exchange (ADR-0067), stored like candles under
   * {@code FUNDING:<symbol>}; when it cannot be loaded, a flat fallback rate charged to both sides.
   *
   * @param symbol instrument
   * @param days days of history wanted
   * @param progress progress lines
   * @return funding
   */
  FundingRates funding(String symbol, int days, Consumer<String> progress) {
    ResearchSettings.SymbolCosts c = settings.costsFor(symbol);
    long interval = c.fundingHours() * 3600L;
    double fallback = fraction(c.fundingFallbackPct());
    String fundingSymbol = FUNDING_PREFIX + symbol;
    try {
      backfill.ensure(fundingSymbol, Timeframe.H1, days, 0, progress);
      Instant now = clock.instant();
      List<Candle> rows =
          candles.findRange(fundingSymbol, Timeframe.H1, now.minus(days + 1, ChronoUnit.DAYS), now);
      long[] times = new long[rows.size()];
      double[] rates = new double[rows.size()];
      for (int i = 0; i < rows.size(); i++) {
        times[i] = rows.get(i).openTime().getEpochSecond();
        rates[i] = rows.get(i).close().doubleValue() / 100;
      }
      log.info("Funding history {}: {} hourly rate(s)", symbol, rows.size());
      return new FundingRates(times, rates, fallback, interval);
    } catch (RuntimeException e) {
      log.warn(
          "Funding history for {} unavailable ({}); charging a flat {}% per settlement",
          symbol,
          e.getMessage(),
          c.fundingFallbackPct());
      return FundingRates.flat(fallback, interval);
    }
  }

  /** The account's limits as the replay needs them. */
  private TradingRules rules(String symbol, DisciplineSettings limits) {
    double dailyLossR =
        limits.dailyLossPct().divide(limits.riskPct(), 4, RoundingMode.HALF_UP).doubleValue();
    return new TradingRules(
        limits.maxTradesPerDay(),
        dailyLossR,
        limits.lossStreak(),
        limits.cooldownMinutes() * 60L,
        disciplineProperties.resetZone(),
        settings.weekendClosedSymbols().contains(symbol));
  }

  /** A percentage as a fraction. */
  private static double fraction(BigDecimal pct) {
    return pct.doubleValue() / 100;
  }

  /** Writes progress lines, at most one a second. */
  private Consumer<String> throttled(long id) {
    long[] last = {0};
    return line -> {
      long nowMs = System.currentTimeMillis();
      if (nowMs - last[0] >= PROGRESS_EVERY_MS) {
        last[0] = nowMs;
        searches.progress(id, line);
      }
      log.debug("Strategy search {}: {}", id, line);
    };
  }

  /** A short, plain error for the trader. */
  private static String plainError(RuntimeException e) {
    String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    return message.length() > 300 ? message.substring(0, 300) : message;
  }
}
