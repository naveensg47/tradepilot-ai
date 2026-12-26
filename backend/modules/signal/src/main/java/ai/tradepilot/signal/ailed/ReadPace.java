package ai.tradepilot.signal.ailed;

import ai.tradepilot.signal.filter.BusyHoursSettings.Session;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Spreads the AI's scheduled reads over the whole budget day (ADR-0128). Before each read it works
 * out what the reads still ahead today would cost and picks the fastest pace the money left can
 * keep up until the budget starts again at 00:00 UTC. So a busy morning makes later reads a little
 * rarer instead of stopping them.
 *
 * <p>Quiet hours slow down before the market opens do. Pure logic, no I/O.
 */
final class ReadPace {

  /**
   * How much longer the gaps between reads are than configured.
   *
   * <p>Ordered from fastest to slowest.
   */
  enum Pace {
    /** As configured. */
    FULL(1, 1),
    /** Quiet hours at half pace. */
    QUIET_HALF(2, 1),
    /** Everything at half pace. */
    HALF(2, 2),
    /** Quiet hours at a quarter, the market opens at half pace: the floor kept for the day. */
    SLOWEST(4, 2);

    private final int quiet;
    private final int open;

    Pace(int quiet, int open) {
      this.quiet = quiet;
      this.open = open;
    }
  }

  private final AiLedSettings settings;
  private final Set<String> led;
  private final int slower;

  /**
   * @param settings intervals, market opens and instruments
   */
  ReadPace(AiLedSettings settings) {
    this(settings, Set.of(), 1);
  }

  /**
   * With markets that are read less often because strategies lead there (ADR-0144).
   *
   * @param settings intervals, market opens and instruments
   * @param led the markets strategies lead
   * @param slower how many times longer their gaps are
   */
  ReadPace(AiLedSettings settings, Set<String> led, int slower) {
    this.settings = settings;
    this.led = Set.copyOf(led);
    this.slower = slower;
  }

  /**
   * The fastest pace whose remaining reads today fit the money left.
   *
   * @param symbols instruments on the schedule
   * @param now the moment of the read
   * @param left dollars the AI's own reads may still use today
   * @param readCost expected dollars of one read
   * @return the pace; {@link Pace#SLOWEST} when even that does not fit
   */
  Pace affordable(List<String> symbols, Instant now, BigDecimal left, BigDecimal readCost) {
    for (Pace pace : Pace.values()) {
      if (costOfRest(symbols, now, pace, readCost).compareTo(left) <= 0) {
        return pace;
      }
    }
    return Pace.SLOWEST;
  }

  /**
   * What the scheduled reads from now to the end of the budget day (UTC) cost at a pace.
   *
   * @param symbols instruments on the schedule
   * @param now the first moment counted
   * @param pace the pace
   * @param readCost expected dollars of one read
   * @return dollars
   */
  BigDecimal costOfRest(List<String> symbols, Instant now, Pace pace, BigDecimal readCost) {
    return costOfRest(symbols, now, pace, readCost, (symbol, at) -> true);
  }

  /**
   * As {@link #costOfRest(List, Instant, Pace, BigDecimal)}, leaving out closed markets.
   *
   * @param symbols instruments on the schedule
   * @param now the first moment counted
   * @param pace the pace
   * @param readCost expected dollars of one read
   * @param open whether an instrument may be read at a moment
   * @return dollars
   */
  BigDecimal costOfRest(
      List<String> symbols,
      Instant now,
      Pace pace,
      BigDecimal readCost,
      BiPredicate<String, Instant> open) {
    Duration candle = settings.base().duration();
    Instant end =
        LocalDate.ofInstant(now, ZoneOffset.UTC)
            .plusDays(1)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant();
    long reads = 0;
    for (Instant close = now; close.isBefore(end); close = close.plus(candle)) {
      for (String symbol : symbols) {
        if (due(symbol, close, pace) && open.test(symbol, close)) {
          reads++;
        }
      }
    }
    return readCost.multiply(BigDecimal.valueOf(reads));
  }

  /**
   * Is a scheduled read due at this candle close?
   *
   * @param symbol instrument symbol
   * @param close close time of a candle
   * @param pace the pace
   * @return {@code true} when due
   */
  boolean due(String symbol, Instant close, Pace pace) {
    return close.getEpochSecond() % step(symbol, close, pace).toSeconds() == 0;
  }

  /**
   * The gap between scheduled reads of an instrument.
   *
   * @param symbol instrument symbol
   * @param at the moment
   * @param pace the pace
   * @return the gap
   */
  Duration step(String symbol, Instant at, Pace pace) {
    boolean open = inFastWindow(at);
    Duration configured =
        settings.everyOf(symbol).orElse(open ? settings.fastEvery() : settings.every());
    int factor = led.contains(symbol) ? slower : 1;
    return configured.multipliedBy((long) factor * (open ? pace.open : pace.quiet));
  }

  /**
   * Is this inside a market open (London or New York), in each city's own time?
   *
   * @param at the moment
   * @return {@code true} during a fast window
   */
  boolean inFastWindow(Instant at) {
    for (Session s : settings.fastWindows()) {
      ZonedDateTime local = at.atZone(s.zone());
      if (s.days().contains(local.getDayOfWeek())
          && !local.toLocalTime().isBefore(s.open())
          && local.toLocalTime().isBefore(s.close())) {
        return true;
      }
    }
    return false;
  }
}
