package ai.tradepilot.backtest.research.search;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.history.HistoryCoverage;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.time.Clock;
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
  private final ResearchInputs inputs;
  private final MarketDataProperties marketData;
  private final ResearchSettings settings;
  private final Clock clock;

  /**
   * @param searches stored searches
   * @param candles research candles
   * @param inputs builds candles, regime labels, costs and account rules for a replay
   * @param marketData followed instruments
   * @param settings search settings
   * @param clock time source
   */
  public StrategySearchService(
      StrategySearchRepository searches,
      ResearchCandleRepository candles,
      ResearchInputs inputs,
      MarketDataProperties marketData,
      ResearchSettings settings,
      Clock clock) {
    this.searches = searches;
    this.candles = candles;
    this.inputs = inputs;
    this.marketData = marketData;
    this.settings = settings;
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
    runSafely(userId, id, request, true);
  }

  /**
   * Runs a search and records the outcome; never throws.
   *
   * @param release clear the one-at-a-time flag afterwards (the caller does it otherwise)
   */
  private void runSafely(UUID userId, long id, SearchRequest request, boolean release) {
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
      if (release) {
        running.set(false);
      }
    }
  }

  /**
   * Runs a search now, on the caller's thread, and stores it like any other (ADR-0067): the daily
   * health check uses it to look for a replacement for an adopted strategy that stopped working.
   *
   * @param userId owner
   * @param request what to search
   * @return the finished search
   * @throws SearchBusyException when another search is running
   */
  public StrategySearchRun runNow(UUID userId, SearchRequest request) {
    SearchRequest resolved = resolve(request);
    if (!running.compareAndSet(false, true)) {
      throw new SearchBusyException();
    }
    try {
      long id = searches.create(userId, resolved, clock.instant());
      runSafely(userId, id, resolved, false);
      return searches.find(userId, id).orElseThrow();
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

    List<HistoryCoverage> coverage = new ArrayList<>();
    for (String symbol : request.symbols()) {
      for (Timeframe tf : timeframes) {
        coverage.add(inputs.ensureHistory(symbol, tf, days, progress));
      }
    }

    DisciplineSettings limits = inputs.limits(userId);
    double riskPct = limits.riskPct().doubleValue();
    List<StrategySearch.SymbolInput> symbolInputs = new ArrayList<>();
    for (String symbol : request.symbols()) {
      progress.accept("Reading " + symbol + " candles");
      Map<Timeframe, Bars> bars = new EnumMap<>(Timeframe.class);
      Map<Timeframe, byte[]> labels = new EnumMap<>(Timeframe.class);
      for (Timeframe tf : timeframes) {
        ResearchInputs.Labelled history = inputs.labelled(symbol, tf, days, progress);
        bars.put(tf, history.bars());
        labels.put(tf, history.labels());
      }
      symbolInputs.add(
          new StrategySearch.SymbolInput(
              symbol,
              bars,
              inputs.costs(symbol, days, progress),
              inputs.rules(symbol, limits),
              labels));
    }
    StrategySearch.Outcome outcome =
        new StrategySearch(settings).run(symbolInputs, request.styles(), riskPct, progress);
    return new SearchResult(
        coverage,
        outcome.windows(),
        outcome.tested(),
        outcome.candidates(),
        (System.nanoTime() - started) / 1_000_000,
        outcome.playbooks(),
        StrategySearch.RULES_VERSION);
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
