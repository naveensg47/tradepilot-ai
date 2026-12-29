package ai.tradepilot.context.macro;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Past hourly prices of the macro markets, told to the AI as they were known at a past moment
 * (ADR-0141), in the same words as the live lines of {@link MacroService}.
 *
 * <p>Only hours that had ended by then are used, and a market whose live price comes late is late
 * here too, so a past read never knows more than a live one would have.
 */
public final class PastMacro {

  private static final Duration BAR = Duration.ofHours(1);

  private final List<Series> markets;
  private final Duration staleAfter;

  /**
   * @param markets the past prices of each market
   * @param staleAfter a price older than this is left out, as in live reads
   */
  PastMacro(List<Series> markets, Duration staleAfter) {
    this.markets = List.copyOf(markets);
    this.staleAfter = staleAfter;
  }

  /**
   * One market's past.
   *
   * @param market the market
   * @param zone the exchange's time zone, which decides where a day ends
   * @param bars hourly closes, oldest first
   */
  record Series(MacroSettings.Market market, ZoneId zone, List<Bar> bars) {

    /** Copies the bars. */
    Series {
      bars = List.copyOf(bars);
    }
  }

  /**
   * One hour.
   *
   * @param end when the hour ended and its close was known
   * @param close the close
   */
  record Bar(Instant end, BigDecimal close) {}

  /**
   * What a read at a past moment would have been told.
   *
   * @param at the moment
   * @return one line per market that was open; empty at the weekend
   */
  public List<String> lines(Instant at) {
    List<String> lines = new ArrayList<>();
    for (Series series : markets) {
      MacroQuote quote = quote(series, at);
      if (quote != null && quote.asOf().isAfter(at.minus(staleAfter))) {
        lines.add(quote.line(at));
      }
    }
    return lines;
  }

  /** The newest price known at a moment, or {@code null} before the first one. */
  private static MacroQuote quote(Series series, Instant at) {
    List<Bar> bars = series.bars();
    int last = lastUntil(bars, at.minus(Duration.ofMinutes(series.market().lateMinutes())));
    if (last < 0) {
      return null;
    }
    Bar now = bars.get(last);
    int hourAgo = lastUntil(bars, now.end().minus(BAR));
    LocalDate today = day(series, now);
    int before = last;
    while (before >= 0 && day(series, bars.get(before)).equals(today)) {
      before--;
    }
    return new MacroQuote(
        series.market(),
        now.close(),
        before < 0 ? null : bars.get(before).close(),
        hourAgo < 0 ? null : bars.get(hourAgo).close(),
        now.end());
  }

  /** The exchange's day an hour belongs to; the hour that ends at midnight is the old day's. */
  private static LocalDate day(Series series, Bar bar) {
    return bar.end().minusSeconds(1).atZone(series.zone()).toLocalDate();
  }

  /** Index of the last bar that had ended by a moment, or -1. */
  private static int lastUntil(List<Bar> bars, Instant until) {
    int low = 0;
    int high = bars.size();
    while (low < high) {
      int mid = (low + high) >>> 1;
      if (bars.get(mid).end().isAfter(until)) {
        high = mid;
      } else {
        low = mid + 1;
      }
    }
    return low - 1;
  }
}
