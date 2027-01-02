package ai.tradepilot.indexes;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The prices around one past day, played back (ADR-0200). {@link #until} is the guard against
 * peeking: a feed made with it never hands out a candle that had not closed by its clock's time.
 *
 * @param market the index
 * @param day the replayed day
 * @param minutes one minute candles from some days before the day to some days after it
 * @param vix the same for India VIX
 * @param days daily candles
 * @param vixSymbol the feed's symbol of India VIX
 */
public record PastTape(
    IndexSettings.Market market,
    LocalDate day,
    List<Candle> minutes,
    List<Candle> vix,
    List<Candle> days,
    String vixSymbol) {

  private static final Duration MINUTE = Duration.ofMinutes(1);

  /** Copies the lists. */
  public PastTape {
    minutes = List.copyOf(minutes);
    vix = List.copyOf(vix);
    days = List.copyOf(days);
  }

  /** The replayed day's own minutes. */
  List<Candle> today() {
    return minutes.stream().filter(c -> IndexMarketData.dayOf(c).equals(day)).toList();
  }

  /**
   * A feed that only knows what had closed by a clock's time.
   *
   * @param clock the replay's clock
   * @param feed the real feed, for the 5 minute to 1 hour candles that adopted strategies look at
   * @return the feed
   */
  IndexCandles until(ReplayClock clock, IndexCandles feed) {
    return (symbol, interval) ->
        switch (interval) {
          case D1 -> closedDays(clock.instant());
          case M1 -> closedMinutes(symbol.equals(vixSymbol) ? vix : minutes, clock.instant());
          // Only an adopted strategy asks for these (ADR-0201).
          default ->
              feed.candles(symbol, interval).stream()
                  .filter(c -> !c.start().plus(interval.length()).isAfter(clock.instant()))
                  .toList();
        };
  }

  /** Days whose trading was over; the running day's candle would give its high and low away. */
  List<Candle> closedDays(Instant now) {
    return days.stream()
        .filter(c ->
            !now.isBefore(
                IndexMarketData.dayOf(c)
                    .atTime(TradingDays.CLOSE)
                    .atZone(TradingDays.INDIA)
                    .toInstant()))
        .toList();
  }

  /** Minutes that had closed. */
  static List<Candle> closedMinutes(List<Candle> all, Instant now) {
    int low = 0;
    int high = all.size();
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (all.get(middle).start().plus(MINUTE).isAfter(now)) {
        high = middle;
      } else {
        low = middle + 1;
      }
    }
    return all.subList(0, low);
  }
}
