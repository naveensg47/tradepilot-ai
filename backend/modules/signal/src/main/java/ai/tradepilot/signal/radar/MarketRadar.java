package ai.tradepilot.signal.radar;

import ai.tradepilot.analysis.priceaction.PriceActionRead;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleFeed;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The multi-timeframe market radar (R15, ADR-0086).
 *
 * <p>For each instrument it loads closed 1m and 5m candles from the analysis feed, builds 3m bars
 * from the 1m ones ({@link ThreeMinuteBars}), runs the price action reader on each size, and lists
 * every setup once with the sizes that show it. Anything missing (a feed error, gaps, too few bars)
 * is written on the size it affects rather than hidden, so the trader knows how far to trust the
 * view.
 *
 * <p>It only reads: it never calls the AI, never places or changes an order, and nothing else in
 * the app acts on it. A reading is kept for {@link RadarSettings#cacheFor()} so a page polling it
 * does not hit the feed each time.
 */
@Service
public class MarketRadar {

  private static final Logger log = LoggerFactory.getLogger(MarketRadar.class);

  /** Candle sizes read, smallest first. */
  static final List<Timeframe> FRAMES = List.of(Timeframe.M1, Timeframe.M3, Timeframe.M5);

  /** Gaps listed by time on one size before the rest are only counted. */
  static final int GAPS_LISTED = 3;

  private final CandleFeed feed;
  private final PriceActionReader reader;
  private final RadarSettings settings;
  private final Clock clock;
  private final Map<String, RadarReading> cache = new ConcurrentHashMap<>();

  /** One lock per instrument, so two requests for the same instrument load its candles once. */
  private final Map<String, Object> locks = new ConcurrentHashMap<>();

  /**
   * @param feed analysis candles (real market by default, ADR-0034)
   * @param reader the price action reader
   * @param settings radar settings
   * @param clock time source
   */
  public MarketRadar(
      CandleFeed feed, PriceActionReader reader, RadarSettings settings, Clock clock) {
    this.feed = feed;
    this.reader = reader;
    this.settings = settings;
    this.clock = clock;
  }

  /** Returns the settings. */
  public RadarSettings settings() {
    return settings;
  }

  /**
   * Readings for every configured instrument, in the configured order.
   *
   * @return the readings; empty when the radar is off
   */
  public List<RadarReading> readAll() {
    if (!settings.enabled()) {
      return List.of();
    }
    return settings.symbols().stream().map(this::reading).toList();
  }

  /**
   * One instrument's reading, from the cache while it is fresh.
   *
   * @param symbol instrument
   * @return the reading
   */
  public RadarReading reading(String symbol) {
    RadarReading cached = cache.get(symbol);
    if (fresh(cached, clock.instant())) {
      return cached;
    }
    // One load per instrument at a time, without holding a map lock during the candle download:
    // ConcurrentHashMap.compute would block other instruments sharing the bin while Delta answers.
    synchronized (locks.computeIfAbsent(symbol, k -> new Object())) {
      Instant now = clock.instant();
      cached = cache.get(symbol);
      if (fresh(cached, now)) {
        return cached;
      }
      RadarReading reading = read(symbol, now);
      cache.put(symbol, reading);
      return reading;
    }
  }

  /** Whether a cached reading may still be served: same minute and within the cache time. */
  private boolean fresh(RadarReading cached, Instant now) {
    return cached != null
        && !cached.at().isAfter(now)
        && cached.at().plus(settings.cacheFor()).isAfter(now)
        && Timeframe.M1.floor(cached.at()).equals(Timeframe.M1.floor(now));
  }

  /**
   * Works out a reading from scratch.
   *
   * @param symbol instrument
   * @param now the moment of the reading; nothing closing after it is read
   * @return the reading
   */
  RadarReading read(String symbol, Instant now) {
    Instant minuteFrom = Timeframe.M1.floor(now.minus(settings.history()));
    Instant fiveFrom = Timeframe.M5.floor(now.minus(settings.fiveMinuteHistory()));

    List<RadarFrame> frames = new ArrayList<>();
    Map<Timeframe, PriceActionRead> reads = new LinkedHashMap<>();

    List<Candle> minutes = load(symbol, Timeframe.M1, minuteFrom, now);
    if (minutes == null) {
      frames.add(unloaded(Timeframe.M1));
      frames.add(unloaded(Timeframe.M3));
    } else {
      List<Candle> closedMinutes = closed(minutes, now);
      frames.add(
          frame(
              Timeframe.M1,
              closedMinutes,
              gaps(closedMinutes, Timeframe.M1, minuteFrom, now),
              reads));
      ThreeMinuteBars.Result three = ThreeMinuteBars.build(minutes, minuteFrom, now);
      List<Instant> threeGaps = three.gaps().stream().map(ThreeMinuteBars.Gap::openTime).toList();
      frames.add(frame(Timeframe.M3, three.bars(), threeGaps, reads));
    }

    HourRange range = null;
    List<Candle> fives = load(symbol, Timeframe.M5, fiveFrom, now);
    if (fives == null) {
      frames.add(unloaded(Timeframe.M5));
    } else {
      range = HourRange.measure(symbol, fives, now);
      List<Candle> closedFives = closed(fives, now);
      frames.add(
          frame(Timeframe.M5, closedFives, gaps(closedFives, Timeframe.M5, fiveFrom, now), reads));
    }

    List<RadarSetup> setups = dedupe(reads);
    Set<Direction> directions = EnumSet.noneOf(Direction.class);
    setups.forEach(s -> directions.add(s.direction()));
    boolean complete = frames.stream().allMatch(f -> f.missing().isEmpty());
    RadarReading reading =
        new RadarReading(symbol, now, frames, setups, directions.size() > 1, complete, range);
    log.debug(
        "Radar {}: {} setup(s), mixed={}, complete={}",
        symbol,
        setups.size(),
        reading.mixed(),
        complete);
    return reading;
  }

  /** Loads candles, or {@code null} when the feed fails. */
  private List<Candle> load(String symbol, Timeframe timeframe, Instant from, Instant now) {
    try {
      return feed.candles(symbol, timeframe, from, now);
    } catch (RuntimeException e) {
      log.warn("Radar could not load {} {} candles: {}", symbol, timeframe.code(), e.toString());
      return null;
    }
  }

  /** A size whose candles could not be loaded. */
  private static RadarFrame unloaded(Timeframe timeframe) {
    return new RadarFrame(
        timeframe.code(),
        0,
        "",
        false,
        List.of(
            "Could not load the " + sourceOf(timeframe) + " candles, so this size is not read."));
  }

  /** The candle size a frame's data comes from (3m is built from 1m). */
  private static String sourceOf(Timeframe timeframe) {
    return timeframe == Timeframe.M3 ? "1m" : timeframe.code();
  }

  /** Candles that closed by {@code now}, oldest first, one per open time. */
  static List<Candle> closed(List<Candle> candles, Instant now) {
    Map<Instant, Candle> byOpen = new java.util.TreeMap<>();
    for (Candle c : candles) {
      if (!c.closeTime().isAfter(now)) {
        byOpen.put(c.openTime(), c);
      }
    }
    return new ArrayList<>(byOpen.values());
  }

  /** Open times of closed candles missing between {@code from} and {@code now}. */
  static List<Instant> gaps(List<Candle> closed, Timeframe timeframe, Instant from, Instant now) {
    Set<Instant> present = new HashSet<>();
    closed.forEach(c -> present.add(c.openTime()));
    List<Instant> missing = new ArrayList<>();
    Duration step = timeframe.duration();
    Instant first = timeframe.floor(from);
    if (first.isBefore(from)) {
      first = first.plus(step);
    }
    for (Instant t = first; !t.plus(step).isAfter(now); t = t.plus(step)) {
      if (!present.contains(t)) {
        missing.add(t);
      }
    }
    return missing;
  }

  /** Reads one size and notes what is missing on it. */
  private RadarFrame frame(
      Timeframe timeframe,
      List<Candle> bars,
      List<Instant> gaps,
      Map<Timeframe, PriceActionRead> reads) {
    List<String> missing = new ArrayList<>();
    if (!gaps.isEmpty()) {
      missing.add(gapNote(timeframe, gaps));
    }
    boolean readable = bars.size() >= PriceActionReader.MIN_CANDLES;
    if (!readable) {
      missing.add(
          "Only %d closed %s bars, %d are needed to read this size."
              .formatted(bars.size(), timeframe.code(), PriceActionReader.MIN_CANDLES));
      return new RadarFrame(timeframe.code(), bars.size(), "", false, missing);
    }
    PriceActionRead read = reader.read(bars);
    reads.put(timeframe, read);
    return new RadarFrame(timeframe.code(), bars.size(), read.structure().plain(), true, missing);
  }

  /** One plain note on the gaps of a size, newest first. */
  private static String gapNote(Timeframe timeframe, List<Instant> gaps) {
    String what =
        timeframe == Timeframe.M3
            ? "%d 3m bar(s) skipped because a 1m candle is missing".formatted(gaps.size())
            : "%d %s candle(s) missing".formatted(gaps.size(), timeframe.code());
    List<String> newest = new ArrayList<>();
    for (int i = gaps.size() - 1; i >= 0 && newest.size() < GAPS_LISTED; i--) {
      newest.add(gaps.get(i).toString());
    }
    return what + " (latest: " + String.join(", ", newest) + ").";
  }

  /**
   * Lists each setup once: the same direction and kind on several sizes is one entry naming all of
   * them. The stop, target and reason come from the largest size, the steadier view.
   */
  static List<RadarSetup> dedupe(Map<Timeframe, PriceActionRead> reads) {
    Map<String, RadarSetup> byKey = new LinkedHashMap<>();
    for (Timeframe timeframe : FRAMES) {
      PriceActionRead read = reads.get(timeframe);
      if (read == null || read.setup().isEmpty()) {
        continue;
      }
      PriceActionSetup s = read.setup().get();
      String key = s.direction() + "/" + s.kind();
      RadarSetup before = byKey.get(key);
      List<String> sizes = new ArrayList<>(before == null ? List.of() : before.timeframes());
      sizes.add(timeframe.code());
      byKey.put(
          key, new RadarSetup(s.direction(), s.kind(), sizes, s.stop(), s.target(), s.reason()));
    }
    return new ArrayList<>(byKey.values());
  }
}
