package ai.tradepilot.indexes;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Closed candles of one index and one length with what the entry rules ask about each of them: its
 * day, the day before, the usual size of a day, and India VIX. Made once, then read by many tries.
 */
final class IndexSeries {

  private static final int RANGE_DAYS = 14;
  private static final int SIZE_CANDLES = 20;

  private final CandleInterval interval;
  private final List<Candle> candles;
  private final Bars bars;
  private final IndicatorCache indicators;
  private final LocalDate[] day;
  private final int[] firstOfDay;
  private final double[] usualDay;
  private final double[] usualCandle;
  private final Candle[] dayBefore;
  private final double[] vix;

  /**
   * @param interval length of the candles
   * @param candles closed candles, oldest first; weekend sessions are left out
   * @param days daily candles that reach further back
   * @param vix India VIX candles of any length
   */
  IndexSeries(CandleInterval interval, List<Candle> candles, List<Candle> days, List<Candle> vix) {
    this.interval = interval;
    this.candles =
        candles.stream()
            .filter(c -> IndexMarketData.dayOf(c).getDayOfWeek().getValue() <= 5)
            .toList();
    int n = this.candles.size();
    this.day = new LocalDate[n];
    this.firstOfDay = new int[n];
    this.usualDay = new double[n];
    this.usualCandle = new double[n];
    this.dayBefore = new Candle[n];
    this.vix = new double[n];
    TreeMap<LocalDate, Integer> dayIndex = new TreeMap<>();
    for (int i = 0; i < days.size(); i++) {
      dayIndex.put(IndexMarketData.dayOf(days.get(i)), i);
    }
    TreeMap<Instant, Double> vixAt = new TreeMap<>();
    vix.forEach(c -> vixAt.put(c.start(), c.close()));
    double size = 0;
    for (int i = 0; i < n; i++) {
      Candle c = this.candles.get(i);
      day[i] = IndexMarketData.dayOf(c);
      firstOfDay[i] = i > 0 && day[i].equals(day[i - 1]) ? firstOfDay[i - 1] : i;
      size += c.high() - c.low();
      if (i >= SIZE_CANDLES) {
        size -=
            this.candles.get(i - SIZE_CANDLES).high() - this.candles.get(i - SIZE_CANDLES).low();
      }
      usualCandle[i] = i + 1 < SIZE_CANDLES ? Double.NaN : size / SIZE_CANDLES;
      // For a day candle the day itself is over, so it counts as known.
      var before =
          interval == CandleInterval.D1 ? dayIndex.floorEntry(day[i]) : dayIndex.lowerEntry(day[i]);
      dayBefore[i] = before == null ? null : days.get(before.getValue());
      usualDay[i] = before == null ? Double.NaN : usual(days, before.getValue());
      var v = vixAt.floorEntry(c.start());
      this.vix[i] = v == null ? Double.NaN : v.getValue();
    }
    this.bars = bars();
    this.indicators = new IndicatorCache(bars);
  }

  /** Average size of the last days up to and including one, gaps not counted. */
  private static double usual(List<Candle> days, int last) {
    if (last + 1 < RANGE_DAYS) {
      return Double.NaN;
    }
    return days.subList(last + 1 - RANGE_DAYS, last + 1).stream()
        .mapToDouble(c -> c.high() - c.low())
        .average()
        .orElseThrow();
  }

  /** The candles as the shared entry rules read them. */
  private Bars bars() {
    int n = candles.size();
    long[] t = new long[n];
    double[] o = new double[n];
    double[] h = new double[n];
    double[] l = new double[n];
    double[] c = new double[n];
    for (int i = 0; i < n; i++) {
      Candle candle = candles.get(i);
      t[i] = candle.start().getEpochSecond();
      o[i] = candle.open();
      h[i] = candle.high();
      l[i] = candle.low();
      c[i] = candle.close();
    }
    return new Bars("INDEX", Timeframe.fromCode(interval.code()), t, o, h, l, c);
  }

  /** Joins candles into longer ones that count from 9:15, for example 5 minutes into 15. */
  static List<Candle> joined(List<Candle> candles, CandleInterval longer) {
    Map<Instant, Candle> out = new TreeMap<>();
    for (Candle c : candles) {
      Instant start = longer.startOf(c.start());
      out.merge(start, new Candle(start, c.open(), c.high(), c.low(), c.close()), Candle::with);
    }
    return List.copyOf(out.values());
  }

  /** Days of the exchange: a weekday without a candle between the first and the last was off. */
  static TradingDays calendar(
      List<Candle> days, TradingDays known, java.util.Set<LocalDate> holidays) {
    Map<LocalDate, Boolean> traded = new HashMap<>();
    days.forEach(c -> traded.put(IndexMarketData.dayOf(c), true));
    java.util.Set<LocalDate> off = new java.util.HashSet<>(holidays);
    LocalDate first = IndexMarketData.dayOf(days.getFirst());
    LocalDate last = IndexMarketData.dayOf(days.getLast());
    first
        .datesUntil(last)
        .filter(d -> known.isTradingDay(d) && !traded.containsKey(d))
        .forEach(off::add);
    return new TradingDays(off);
  }

  int size() {
    return candles.size();
  }

  Candle candle(int i) {
    return candles.get(i);
  }

  IndicatorCache indicators() {
    return indicators;
  }

  List<Candle> candles() {
    return candles;
  }

  /** The India day of a candle. */
  LocalDate day(int i) {
    return day[i];
  }

  /** Index of the first candle of the same day. */
  int firstOfDay(int i) {
    return firstOfDay[i];
  }

  /** Usual size of a day in points, as known at the candle's close; NaN with too few days. */
  double usualDay(int i) {
    return usualDay[i];
  }

  /** Average size of the last 20 candles in points; NaN with fewer. */
  double usualCandle(int i) {
    return usualCandle[i];
  }

  /** The full trading day before the candle's day; for day candles the day itself. May be null. */
  Candle dayBefore(int i) {
    return dayBefore[i];
  }

  /** India VIX at the candle; NaN when unknown. */
  double vix(int i) {
    return vix[i];
  }

  /** When a candle closes; never after trading ends. */
  Instant end(int i) {
    Instant close = day[i].atTime(TradingDays.CLOSE).atZone(TradingDays.INDIA).toInstant();
    if (interval == CandleInterval.D1) {
      return close;
    }
    Instant end = candles.get(i).start().plus(interval.length());
    return end.isBefore(close) ? end : close;
  }

  /** India time at which a candle closes. */
  LocalTime endTime(int i) {
    return end(i).atZone(TradingDays.INDIA).toLocalTime();
  }
}
