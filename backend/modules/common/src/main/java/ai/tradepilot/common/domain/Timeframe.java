package ai.tradepilot.common.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

/**
 * Candle timeframes supported by the platform.
 *
 * <p>Each value carries the exchange-neutral resolution code (for example {@code 1h}) and its
 * duration. All candle boundaries are aligned to the Unix epoch in UTC, which matches how Delta
 * Exchange buckets OHLC data.
 */
public enum Timeframe {
  M1("1m", Duration.ofMinutes(1)),
  /** Built from three 1m candles by the market radar (R15); never ingested or stored. */
  M3("3m", Duration.ofMinutes(3)),
  M5("5m", Duration.ofMinutes(5)),
  M15("15m", Duration.ofMinutes(15)),
  M30("30m", Duration.ofMinutes(30)),
  H1("1h", Duration.ofHours(1)),
  H4("4h", Duration.ofHours(4)),
  D1("1d", Duration.ofDays(1));

  private final String code;
  private final Duration duration;

  /**
   * @param code resolution code used in configuration and exchange APIs
   * @param duration length of one candle
   */
  Timeframe(String code, Duration duration) {
    this.code = code;
    this.duration = duration;
  }

  /** Returns the resolution code, for example {@code 15m}. */
  public String code() {
    return code;
  }

  /** Returns the length of one candle. */
  public Duration duration() {
    return duration;
  }

  /**
   * Resolves a timeframe from its resolution code.
   *
   * @param code resolution code such as {@code 1h}; case-insensitive
   * @return the matching timeframe
   * @throws IllegalArgumentException if the code is unknown
   */
  public static Timeframe fromCode(String code) {
    return Arrays.stream(values())
        .filter(tf -> tf.code.equalsIgnoreCase(code))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown timeframe code: " + code));
  }

  /**
   * Returns the open time of the candle that contains {@code instant}.
   *
   * @param instant any point in time
   * @return the epoch-aligned start of the enclosing candle
   */
  public Instant floor(Instant instant) {
    long size = duration.toSeconds();
    return Instant.ofEpochSecond(Math.floorDiv(instant.getEpochSecond(), size) * size);
  }

  /**
   * Returns the open time of the most recent candle that has fully closed at {@code now}.
   *
   * @param now the current time
   * @return open time of the last closed candle
   */
  public Instant lastClosedOpenTime(Instant now) {
    return floor(now).minus(duration);
  }

  /**
   * Tells whether a candle opening at {@code openTime} has closed at {@code now}.
   *
   * @param openTime candle open time
   * @param now the current time
   * @return {@code true} if the candle's close time is not after {@code now}
   */
  public boolean isClosed(Instant openTime, Instant now) {
    return !openTime.plus(duration).isAfter(now);
  }
}
