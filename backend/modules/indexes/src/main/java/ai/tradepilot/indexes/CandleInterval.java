package ai.tradepilot.indexes;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

/** Lengths of candle the free feed serves, and how far back it goes for each. */
public enum CandleInterval {
  /** One minute, the last five days. */
  M1("1m", "5d", "5d", Duration.ofMinutes(1), Duration.ofSeconds(20)),
  /** Five minutes, the last month. */
  M5("5m", "1mo", "60d", Duration.ofMinutes(5), Duration.ofSeconds(30)),
  /** Fifteen minutes, the last month. */
  M15("15m", "1mo", "60d", Duration.ofMinutes(15), Duration.ofMinutes(1)),
  /** One hour, the last half year. */
  H1("1h", "6mo", "730d", Duration.ofHours(1), Duration.ofMinutes(1)),
  /** One day, the last two years. */
  D1("1d", "2y", "10y", Duration.ofDays(1), Duration.ofMinutes(5));

  private final String code;
  private final String range;
  private final String longest;
  private final Duration length;
  private final Duration keep;

  /**
   * @param code name in the feed and in the API
   * @param range how far back is asked for
   * @param longest the most the feed has
   * @param length length of a candle
   * @param keep how long an answer is used before the feed is asked again
   */
  CandleInterval(String code, String range, String longest, Duration length, Duration keep) {
    this.code = code;
    this.range = range;
    this.longest = longest;
    this.length = length;
    this.keep = keep;
  }

  /**
   * Finds an interval by its name.
   *
   * @param code for example {@code 5m}
   * @return the interval, or empty for an unknown name
   */
  public static Optional<CandleInterval> of(String code) {
    return Arrays.stream(values()).filter(i -> i.code.equals(code)).findFirst();
  }

  /** Name in the feed and in the API. */
  String code() {
    return code;
  }

  /** How far back the feed is asked. */
  String range() {
    return range;
  }

  /** The most the feed has, for tests on past prices (ADR-0201). */
  String longest() {
    return longest;
  }

  /** Length of one candle. */
  Duration length() {
    return length;
  }

  /** How long an answer stays fresh. */
  Duration keep() {
    return keep;
  }

  /**
   * The start of the candle a moment belongs to. Hours count from 9:15, when trading starts; the
   * feed stamps the newest, unfinished candle with the last trade instead of its start.
   */
  Instant startOf(Instant at) {
    if (this == D1) {
      return at.atZone(TradingDays.INDIA).toLocalDate().atStartOfDay(TradingDays.INDIA).toInstant();
    }
    long open =
        at.atZone(TradingDays.INDIA)
            .toLocalDate()
            .atTime(TradingDays.OPEN)
            .atZone(TradingDays.INDIA)
            .toEpochSecond();
    long steps = Math.floorDiv(at.getEpochSecond() - open, length.toSeconds());
    return Instant.ofEpochSecond(open + steps * length.toSeconds());
  }
}
