package ai.tradepilot.backtest.mapreplay;

import ai.tradepilot.backtest.BacktestSettings;
import ai.tradepilot.backtest.mapreplay.MapReplayReport.Costs;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.history.HistoryBackfill;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.InstrumentCatalog;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Runs the trade-map replay (ADR-0063, Phase A): loads the period's ideas, makes sure real-market
 * 1-minute candles cover them (fetched once into {@code research_candle}), and replays each idea in
 * both windows. No AI call and no order; one replay runs at a time.
 */
@Service
public class MapReplayService {

  private static final Logger log = LoggerFactory.getLogger(MapReplayService.class);

  /** A day of candles before the period start, so the first ideas have their arming minute. */
  private static final int EXTRA_DAYS = 1;

  private final ReplayIdeaSource ideas;
  private final HistoryBackfill backfill;
  private final ResearchCandleRepository candles;
  private final InstrumentCatalog instruments;
  private final BacktestSettings fees;
  private final MapReplaySettings settings;
  private final Clock clock;
  private final ReentrantLock running = new ReentrantLock();

  /**
   * @param ideas stored trade-map ideas
   * @param backfill loads real-market candle history
   * @param candles stored research candles
   * @param instruments tick sizes for slippage
   * @param fees the backtest's fees and slippage
   * @param settings replay windows and limits
   * @param clock time source
   */
  public MapReplayService(
      ReplayIdeaSource ideas,
      HistoryBackfill backfill,
      ResearchCandleRepository candles,
      InstrumentCatalog instruments,
      BacktestSettings fees,
      MapReplaySettings settings,
      Clock clock) {
    this.ideas = ideas;
    this.backfill = backfill;
    this.candles = candles;
    this.instruments = instruments;
    this.fees = fees;
    this.settings = settings;
    this.clock = clock;
  }

  /** The replay's limits, for the API's validation. */
  public MapReplaySettings settings() {
    return settings;
  }

  /**
   * Replays the ideas armed in the last {@code days} days.
   *
   * @param days 1 to {@link MapReplaySettings#maxDays()}
   * @return the report
   * @throws IllegalArgumentException for days out of range
   * @throws IllegalStateException when a replay is already running
   */
  public MapReplayReport run(int days) {
    if (days < 1 || days > settings.maxDays()) {
      throw new IllegalArgumentException("days must be between 1 and " + settings.maxDays());
    }
    if (!running.tryLock()) {
      throw new IllegalStateException("A replay is already running; try again in a minute.");
    }
    try {
      return replay(days);
    } finally {
      running.unlock();
    }
  }

  /** Does the work under the lock. */
  private MapReplayReport replay(int days) {
    Instant now = clock.instant();
    Instant since = now.minus(days, ChronoUnit.DAYS);
    List<ReplayIdea> period = ideas.ideas(since);
    Map<String, List<ReplayIdea>> bySymbol =
        period.stream()
            .collect(Collectors.groupingBy(ReplayIdea::symbol, TreeMap::new, Collectors.toList()));
    List<ReplayResult> asLived = new ArrayList<>();
    List<ReplayResult> toExpiry = new ArrayList<>();
    Map<String, Costs> costsUsed = new LinkedHashMap<>();
    bySymbol.forEach((symbol, list) -> {
      backfill.ensure(symbol, Timeframe.M1, days + EXTRA_DAYS, 0, line -> {});
      List<Candle> series =
          candles.findRange(symbol, Timeframe.M1, since.minus(1, ChronoUnit.HOURS), now);
      CostModel costs = costs(symbol);
      costsUsed.put(
          symbol,
          new Costs(
              fees.makerFeePct().doubleValue(),
              fees.takerFeePct().doubleValue(),
              fees.feeTaxPct().doubleValue(),
              costs.slippagePoints()));
      for (ReplayIdea idea : list) {
        asLived.add(
            MapReplayEngine.replay(
                idea,
                series,
                ReplayWindow.AS_LIVED,
                costs,
                settings.timeStop(),
                settings.maxHold()));
        toExpiry.add(
            MapReplayEngine.replay(
                idea,
                series,
                ReplayWindow.TO_EXPIRY,
                costs,
                settings.timeStop(),
                settings.maxHold()));
      }
      log.info(
          "Map replay {}: {} idea(s) on {} one-minute candle(s)",
          symbol,
          list.size(),
          series.size());
    });
    MapReplayReport report =
        new MapReplayReport(
            since,
            now,
            days,
            List.of(
                MapReplaySummary.window(ReplayWindow.AS_LIVED, asLived),
                MapReplaySummary.window(ReplayWindow.TO_EXPIRY, toExpiry)),
            MapReplaySummary.split(asLived, ReplayResult::symbol),
            MapReplaySummary.split(asLived, ReplayResult::setupType),
            MapReplaySummary.split(asLived, r -> Integer.toString(r.conviction())),
            MapReplaySummary.split(toExpiry, ReplayResult::liveEnd),
            costsUsed,
            settings.timeStop().toMinutes(),
            settings.maxHold().toHours(),
            MapReplaySummary.newest(asLived));
    MapReplayReport.Stats plan = report.windows().getFirst().planRule();
    log.info(
        "Map replay over {} day(s): {} idea(s), {} finished trade(s), expectancy {} R"
            + " (95% range {} to {}) by the plan rule after costs",
        days, period.size(), plan.trades(), plan.averageR(), plan.lowR(), plan.highR());
    return report;
  }

  /**
   * Real-market 1-minute candles over a window, fetched once into {@code research_candle} when
   * missing (ADR-0066 reuses them for the day replay).
   *
   * @param symbol instrument
   * @param from start of the window
   * @param to end of the window
   * @return candles, oldest first; empty when the history could not be loaded
   */
  public List<Candle> oneMinuteCandles(String symbol, Instant from, Instant to) {
    long days = Math.max(1, ChronoUnit.DAYS.between(from, clock.instant()) + EXTRA_DAYS);
    backfill.ensure(
        symbol, Timeframe.M1, (int) Math.min(days, settings.maxDays() + 1L), 0, l -> {});
    return candles.findRange(symbol, Timeframe.M1, from, to);
  }

  /**
   * Replays one idea to its expiry with the replay's costs and limits: "what if it had been left to
   * run" (ADR-0066).
   *
   * @param idea the idea
   * @param series 1-minute candles from before its arming
   * @return the result
   */
  public ReplayResult toExpiry(ReplayIdea idea, List<Candle> series) {
    return MapReplayEngine.replay(
        idea,
        series,
        ReplayWindow.TO_EXPIRY,
        costs(idea.symbol()),
        settings.timeStop(),
        settings.maxHold());
  }

  /** The backtest's costs for an instrument, slippage in its own points. */
  private CostModel costs(String symbol) {
    double tick = tickSize(symbol);
    return new CostModel(
        fees.makerFeePct().doubleValue() / 100,
        fees.takerFeePct().doubleValue() / 100,
        fees.feeTaxPct().doubleValue() / 100,
        tick * fees.slippageTicks());
  }

  /** The instrument's tick size from the exchange, or the configured fallback when it is down. */
  private double tickSize(String symbol) {
    try {
      return instruments.get(symbol).tickSize().doubleValue();
    } catch (RuntimeException e) {
      BigDecimal fallback = settings.fallbackTickSizes().get(symbol);
      if (fallback == null) {
        throw new IllegalStateException(
            "Could not read the tick size of " + symbol + " from the exchange: " + e.getMessage(),
            e);
      }
      log.warn(
          "Map replay {}: exchange unavailable ({}); using the configured tick size {}",
          symbol,
          e.getMessage(),
          fallback);
      return fallback.doubleValue();
    }
  }
}
