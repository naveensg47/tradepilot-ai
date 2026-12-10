package ai.tradepilot.signal.targetcheck;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Answers "how often would my own target have been hit before the stop?" (option B, ADR-0025).
 *
 * <p>Two views, both from stored candles and without any AI call:
 *
 * <ul>
 *   <li><b>Trend setups</b>, per signal candle size (15m, 1h, 4h): at every candle close in a
 *       trending regime, a trade in the trend's direction at the close with the code's own stop
 *       (swing ± 0.25 ATR, 1-3 ATR). These are the setups the AI is asked to judge, so the numbers
 *       show what the point target means on each candle size. One setup at a time, like the
 *       autopilot.
 *   <li><b>Real signals</b>: the AI's own signals, with their limit entry and stop.
 * </ul>
 *
 * <p>Replays use the finest stored candles (15 minutes by default), and a candle touching both the
 * stop and the target counts as the stop. Results are before fees. A run reads about 90 days of
 * candles three times and takes several seconds, so each answer is kept for {@link #CACHE_FOR}.
 */
@Service
public class TargetCheck {

  /** Candle sizes compared, when stored: the trading styles' sizes and 4 hours. */
  static final List<Timeframe> SIZES =
      List.of(Timeframe.M5, Timeframe.M15, Timeframe.H1, Timeframe.H4);

  private static final Logger log = LoggerFactory.getLogger(TargetCheck.class);

  /** How long one answer is reused; new candles arrive every 15 minutes at most. */
  static final Duration CACHE_FOR = Duration.ofMinutes(15);

  private final Map<String, TargetCheckReport> cache = new ConcurrentHashMap<>();

  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;
  private final LevelCalculator levels;
  private final InstrumentCatalog instruments;
  private final PastSignalReader signals;
  private final MarketDataProperties marketData;
  private final TargetCheckSettings settings;
  private final Clock clock;

  /**
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param levels the code's stop and target rules
   * @param instruments tick sizes
   * @param signals past AI signals
   * @param marketData followed instruments and stored candle sizes
   * @param settings target check settings
   * @param clock time source
   */
  public TargetCheck(
      CandleRepository candles,
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      LevelCalculator levels,
      InstrumentCatalog instruments,
      PastSignalReader signals,
      MarketDataProperties marketData,
      TargetCheckSettings settings,
      Clock clock) {
    this.candles = candles;
    this.indicators = indicators;
    this.regimes = regimes;
    this.levels = levels;
    this.instruments = instruments;
    this.signals = signals;
    this.marketData = marketData;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Returns the trader's default point target for an instrument.
   *
   * @param symbol instrument symbol
   * @return the configured points, or {@code null} when none is configured
   */
  public BigDecimal defaultPoints(String symbol) {
    return settings.points().get(symbol);
  }

  /**
   * Runs the check for one instrument.
   *
   * @param symbol a followed instrument
   * @param points target in price points, positive
   * @return the report
   * @throws IllegalArgumentException for an unknown instrument or a non-positive target
   */
  public TargetCheckReport run(String symbol, BigDecimal points) {
    if (!marketData.symbols().contains(symbol)) {
      throw new IllegalArgumentException("Unknown instrument: " + symbol);
    }
    if (points == null || points.signum() <= 0) {
      throw new IllegalArgumentException("points must be positive");
    }
    Instant now = clock.instant();
    String key = symbol + "|" + points.stripTrailingZeros().toPlainString();
    TargetCheckReport cached = cache.get(key);
    if (cached != null && cached.to().plus(CACHE_FOR).isAfter(now)) {
      log.debug("Target check {} served from cache ({})", key, cached.to());
      return cached;
    }
    TargetCheckReport report = compute(symbol, points, now);
    cache.put(key, report);
    return report;
  }

  /** Runs the replays; see {@link #run}. */
  private TargetCheckReport compute(String symbol, BigDecimal points, Instant now) {
    long started = System.nanoTime();
    Instant from = now.minus(Duration.ofDays(settings.days()));
    Timeframe replaySize = marketData.resolvedTimeframes().getFirst();
    Replay replay = new Replay(candles.findRange(symbol, replaySize, from, now));
    BigDecimal tick = instruments.get(symbol).tickSize();

    List<TargetCheckRow> rows = new ArrayList<>();
    for (Timeframe size : SIZES) {
      if (marketData.stores(size)) {
        rows.add(trendSetups(symbol, size, points, from, now, tick, replay));
      }
    }
    TargetCheckRow real = realSignals(symbol, points, from, now, replay);
    log.info(
        "Target check {} +{} points over {} days: {} candle size(s), {} real signal(s), {} ms",
        symbol,
        points.toPlainString(),
        settings.days(),
        rows.size(),
        real.setups() + real.notFilled(),
        (System.nanoTime() - started) / 1_000_000);
    return new TargetCheckReport(symbol, points, from, now, rows, real);
  }

  /** Replays trend setups on one candle size. */
  private TargetCheckRow trendSetups(
      String symbol,
      Timeframe size,
      BigDecimal points,
      Instant from,
      Instant now,
      BigDecimal tick,
      Replay replay) {
    Instant loadFrom = from.minus(size.duration().multipliedBy(indicators.settings().minBars()));
    List<Candle> history = candles.findRange(symbol, size, loadFrom, now);
    if (history.size() < indicators.settings().minBars()) {
      log.info(
          "Target check {} {}: only {} candles stored, need {}",
          symbol,
          size.code(),
          history.size(),
          indicators.settings().minBars());
      return TargetCheckRow.of(size, List.of());
    }
    IndicatorSeries series = indicators.calculate(history);
    List<RegimeAssessment> labels = regimes.classifyEach(series);
    Duration hold = size.duration().multipliedBy(settings.maxHoldBars());
    List<ReplayResult> results = new ArrayList<>();
    Instant busyUntil = Instant.MIN;

    for (int i = indicators.settings().minBars() - 1; i <= series.lastIndex(); i++) {
      Candle candle = history.get(i);
      Instant signalTime = candle.openTime().plus(size.duration());
      RegimeAssessment label = labels.get(i);
      if (candle.openTime().isBefore(from)
          || signalTime.isBefore(busyUntil)
          || label == null
          || !label.regime().isTrending()) {
        continue;
      }
      Instant end = signalTime.plus(hold);
      if (end.isAfter(now)) {
        break;
      }
      Direction direction =
          label.regime() == MarketRegime.TRENDING_UP ? Direction.LONG : Direction.SHORT;
      TradeLevels plan;
      try {
        plan = levels.calculate(direction, candle.close(), series.snapshotAt(i), tick);
      } catch (IllegalArgumentException e) {
        log.debug("Skipping {} {} {}: {}", symbol, size.code(), candle.openTime(), e.getMessage());
        continue;
      }
      ReplayResult result =
          CandleReplay.replay(
              direction,
              plan.entry(),
              plan.stop(),
              plan.target1(),
              points,
              signalTime,
              null,
              end,
              replay.after(signalTime));
      results.add(result);
      busyUntil = result.timeToTarget() != null ? signalTime.plus(result.timeToTarget()) : end;
      if (result.outcome() == TargetOutcome.STOP) {
        busyUntil = stopTime(replay.after(signalTime), end, direction, plan.stop());
      }
    }
    return TargetCheckRow.of(size, results);
  }

  /** Replays the AI's real signals with their own limit entry and stop. */
  private TargetCheckRow realSignals(
      String symbol, BigDecimal points, Instant from, Instant now, Replay replay) {
    List<ReplayResult> results = new ArrayList<>();
    for (PastSignal s : signals.find(symbol, from, now)) {
      Instant end =
          s.signalTime().plus(s.timeframe().duration().multipliedBy(settings.maxHoldBars()));
      if (end.isAfter(now)) {
        continue;
      }
      results.add(
          CandleReplay.replay(
              s.direction(),
              s.entry(),
              s.stop(),
              s.target1(),
              points,
              s.signalTime(),
              s.signalTime().plus(s.timeframe().duration()),
              end,
              replay.after(s.signalTime())));
    }
    return TargetCheckRow.of(null, results);
  }

  /** Returns the close time of the candle that hit the stop, so the next setup starts after it. */
  private static Instant stopTime(
      List<Candle> after, Instant end, Direction direction, BigDecimal stop) {
    for (Candle c : after) {
      if (!c.openTime().isBefore(end)) {
        break;
      }
      boolean hit =
          direction == Direction.LONG
              ? c.low().compareTo(stop) <= 0
              : c.high().compareTo(stop) >= 0;
      if (hit) {
        return c.openTime().plus(c.timeframe().duration());
      }
    }
    return end;
  }

  /** Replay candles with their open times indexed once for fast lookups. */
  private static final class Replay {
    private final List<Candle> candles;
    private final List<Instant> openTimes;

    /**
     * @param candles replay candles, oldest first
     */
    Replay(List<Candle> candles) {
      this.candles = candles;
      this.openTimes = candles.stream().map(Candle::openTime).toList();
    }

    /** Returns the candles opening at or after {@code time} (binary search, no copy). */
    List<Candle> after(Instant time) {
      int index = Collections.binarySearch(openTimes, time);
      return candles.subList(index >= 0 ? index : -index - 1, candles.size());
    }
  }
}
