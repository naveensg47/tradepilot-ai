package ai.tradepilot.signal.radar;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Builds 3m bars from 1m candles (R15, ADR-0086). Pure logic, safe from many threads.
 *
 * <p>Rules:
 *
 * <ul>
 *   <li>Buckets are aligned to the Unix epoch in UTC, like every other candle size: a 3m bar opens
 *       at a multiple of 180 seconds.
 *   <li>Only 1m candles that have closed by {@code now} are used; the forming one is dropped.
 *   <li>A 3m bar is made only when its bucket has ended by {@code now} and all three 1m candles are
 *       there. A bar never reads a minute after its own close, so there is no lookahead.
 *   <li>A bucket with a missing minute is not made up from the other two: it is skipped and listed
 *       with the missing minutes, so the caller can say so.
 * </ul>
 */
public final class ThreeMinuteBars {

  /** 1m candles in one 3m bar. */
  static final int PARTS = 3;

  private ThreeMinuteBars() {}

  /**
   * A bucket that could not be made because 1m candles are missing.
   *
   * @param openTime the 3m bucket's open time
   * @param missing open times of the missing 1m candles
   */
  public record Gap(Instant openTime, List<Instant> missing) {

    /** Copies the list. */
    public Gap {
      missing = List.copyOf(missing);
    }
  }

  /**
   * The result of one build.
   *
   * @param bars complete 3m bars, oldest first
   * @param gaps buckets skipped for missing minutes, oldest first
   * @param minutesUsed closed 1m candles that went in
   * @param formingDropped 1m candles dropped because they had not closed at {@code now}
   */
  public record Result(List<Candle> bars, List<Gap> gaps, int minutesUsed, int formingDropped) {

    /** Copies the lists. */
    public Result {
      bars = List.copyOf(bars);
      gaps = List.copyOf(gaps);
    }
  }

  /**
   * Builds 3m bars.
   *
   * @param oneMinute 1m candles of one instrument, any order; duplicates keep the last
   * @param from start of the window: buckets before it are not checked for gaps
   * @param now the current time; nothing after it is read
   * @return the bars and the gaps
   */
  public static Result build(List<Candle> oneMinute, Instant from, Instant now) {
    Map<Instant, Candle> closed = new TreeMap<>();
    int forming = 0;
    for (Candle c : oneMinute) {
      if (c.timeframe() != Timeframe.M1) {
        throw new IllegalArgumentException(
            "3m bars are built from 1m candles, got " + c.timeframe());
      }
      if (c.closeTime().isAfter(now)) {
        forming++;
        continue;
      }
      closed.put(c.openTime(), c);
    }
    List<Candle> bars = new ArrayList<>();
    List<Gap> gaps = new ArrayList<>();
    Instant first = Timeframe.M3.floor(from);
    if (first.isBefore(from)) {
      first = first.plus(Timeframe.M3.duration());
    }
    for (Instant bucket = first;
        !bucket.plus(Timeframe.M3.duration()).isAfter(now);
        bucket = bucket.plus(Timeframe.M3.duration())) {
      List<Candle> parts = new ArrayList<>(PARTS);
      List<Instant> missing = new ArrayList<>();
      for (int i = 0; i < PARTS; i++) {
        Instant minute = bucket.plus(Timeframe.M1.duration().multipliedBy(i));
        Candle part = closed.get(minute);
        if (part == null) {
          missing.add(minute);
        } else {
          parts.add(part);
        }
      }
      if (missing.isEmpty()) {
        bars.add(merge(bucket, parts));
      } else {
        gaps.add(new Gap(bucket, missing));
      }
    }
    return new Result(bars, gaps, closed.size(), forming);
  }

  /** One 3m bar from its three 1m candles, oldest first. */
  private static Candle merge(Instant openTime, List<Candle> parts) {
    BigDecimal high = parts.get(0).high();
    BigDecimal low = parts.get(0).low();
    BigDecimal volume = BigDecimal.ZERO;
    for (Candle p : parts) {
      high = high.max(p.high());
      low = low.min(p.low());
      volume = volume.add(p.volume());
    }
    return new Candle(
        parts.get(0).symbol(),
        Timeframe.M3,
        openTime,
        parts.get(0).open(),
        high,
        low,
        parts.get(parts.size() - 1).close(),
        volume);
  }
}
