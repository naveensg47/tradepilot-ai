package ai.tradepilot.indexes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * What was known about an index at one moment of a past day, as text for the AI (ADR-0200). It
 * reads only through {@link PastTape#closedMinutes} and {@link PastTape#closedDays}.
 */
final class IndexDayFacts {

  private static final int DAYS_SHOWN = 10;
  private static final int FIFTEENS_SHOWN = 30;
  private static final int FIVES_SHOWN = 24;
  private static final int TREND_DAYS = 50;
  private static final int RANGE_DAYS = 14;
  private static final int OPENING_MINUTES = 15;

  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH).withZone(TradingDays.INDIA);
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH).withZone(TradingDays.INDIA);

  private IndexDayFacts() {}

  /**
   * Writes the facts.
   *
   * @param tape the prices
   * @param at the moment
   * @param options weekly options
   * @param tradingDays exchange calendar
   * @return the text
   */
  static String describe(
      PastTape tape, Instant at, IndexOptionSettings options, TradingDays tradingDays) {
    List<Candle> minutes = PastTape.closedMinutes(tape.minutes(), at);
    List<Candle> today =
        minutes.stream().filter(c -> IndexMarketData.dayOf(c).equals(tape.day())).toList();
    List<Candle> days = tape.closedDays(at);
    List<Candle> vix = PastTape.closedMinutes(tape.vix(), at);
    List<Candle> fives = IndexPastDays.joined(minutes, CandleInterval.M5);
    List<Candle> fifteens = IndexPastDays.joined(minutes, CandleInterval.M15);
    double price = minutes.getLast().close();
    Candle before = days.getLast();
    LocalDate expiry =
        tradingDays.expiry(tape.day(), options.contract(tape.market().key()).expiryDay(), 0);
    List<Candle> opening = today.stream().limit(OPENING_MINUTES).toList();
    StringBuilder out = new StringBuilder();
    line(
        out,
        "Market: %s. Now: %s India time, trading 09:15 to 15:30.",
        tape.market().name(),
        TIME.format(at));
    line(out, "Price now: %.2f. India VIX: %.2f.", price, vix.getLast().close());
    line(
        out,
        "Weekly options expire %s.",
        expiry.equals(tape.day()) ? "today" : DAY.format(expiry.atStartOfDay(TradingDays.INDIA)));
    line(out, "");
    line(out, "Price levels:");
    line(
        out,
        "- Previous day: high %.2f, low %.2f, close %.2f.",
        before.high(),
        before.low(),
        before.close());
    line(
        out,
        "- Today: open %.2f, high %.2f, low %.2f, %+.2f%% since the previous close.",
        today.getFirst().open(),
        high(today),
        low(today),
        (price - before.close()) / before.close() * 100);
    line(out, "- First 15 minutes: high %.2f, low %.2f.", high(opening), low(opening));
    Double average = IndexMarketData.average(days, price);
    if (average != null) {
      line(out, "- Average price of %d days: %.2f.", TREND_DAYS, average);
    }
    List<Candle> lastFives =
        fives.subList(Math.max(0, fives.size() - DayPush.RANGE_CANDLES), fives.size());
    line(
        out,
        "- Usual size: a 5 minute candle %.1f points, a day %.0f points.",
        size(lastFives),
        size(days.subList(Math.max(0, days.size() - RANGE_DAYS), days.size())));
    line(out, "");
    line(out, "Days before, oldest first (day: open high low close):");
    days.subList(Math.max(0, days.size() - DAYS_SHOWN), days.size())
        .forEach(c -> line(out, "%s: %s", DAY.format(c.start()), prices(c)));
    line(out, "");
    line(out, "15 minute candles, oldest first (start: open high low close):");
    out.append(list(fifteens, FIFTEENS_SHOWN));
    line(out, "");
    line(out, "5 minute candles, oldest first:");
    out.append(list(fives, FIVES_SHOWN));
    return out.toString();
  }

  /** The newest candles, one per line. */
  private static String list(List<Candle> candles, int shown) {
    return candles.subList(Math.max(0, candles.size() - shown), candles.size()).stream()
        .map(c -> TIME.format(c.start()) + ": " + prices(c) + "\n")
        .collect(Collectors.joining());
  }

  private static String prices(Candle c) {
    return String.format(
        Locale.ROOT, "%.2f %.2f %.2f %.2f", c.open(), c.high(), c.low(), c.close());
  }

  private static void line(StringBuilder out, String text, Object... values) {
    out.append(String.format(Locale.ROOT, text, values)).append('\n');
  }

  private static double high(List<Candle> candles) {
    return candles.stream().mapToDouble(Candle::high).max().orElseThrow();
  }

  private static double low(List<Candle> candles) {
    return candles.stream().mapToDouble(Candle::low).min().orElseThrow();
  }

  private static double size(List<Candle> candles) {
    return candles.stream().mapToDouble(c -> c.high() - c.low()).average().orElse(0);
  }
}
