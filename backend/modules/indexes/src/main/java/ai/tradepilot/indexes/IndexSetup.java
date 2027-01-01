package ai.tradepilot.indexes;

import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Kinds of entry the search tries on Nifty and Sensex (ADR-0201). The first six are the ones
 * Bitcoin and gold are searched with; the others use what those markets don't have: an opening, a
 * close and a day before.
 */
public enum IndexSetup {
  /** See {@link SetupFamily#TREND_PULLBACK}. */
  PULLBACK("Pullback in a trend", SetupFamily.TREND_PULLBACK),
  /** See {@link SetupFamily#BREAKOUT}. */
  BREAKOUT("Breakout", SetupFamily.BREAKOUT),
  /** See {@link SetupFamily#EMA_CROSS}. */
  TREND_TURN("Trend turn", SetupFamily.EMA_CROSS),
  /** See {@link SetupFamily#MEAN_REVERSION}. */
  EXTREME("Bounce from an extreme", SetupFamily.MEAN_REVERSION),
  /** See {@link SetupFamily#SWEEP_RECLAIM}. */
  FAILED_BREAK("Failed stop hunt", SetupFamily.SWEEP_RECLAIM),
  /** See {@link SetupFamily#TREND_DIP}. */
  DIP("Shallow dip in a trend", SetupFamily.TREND_DIP),
  /** The price pushes on in the direction it has gone since yesterday's close ({@link DayPush}). */
  DAY_PUSH("Push with the day", null),
  /** First close beyond the day's first minutes. */
  OPENING_RANGE("Opening range break", null),
  /** First close of the day beyond the high or low of the day before. */
  DAY_BEFORE("Break of yesterday's range", null),
  /** After the first candle of a day that opened far from yesterday's close. */
  GAP("Opening gap", null),
  /** Joins a strong day in its last hour. */
  LATE_MOVE("Last-hour push", null),
  /** On the side of the long average, whenever no trade runs. */
  TREND_SIDE("Side of the average", null),
  /** Several days in a row against the trend. */
  RUN_OF_DAYS("Turn after a run of days", null),
  /** The price leaves an unusually quiet day. */
  QUIET_DAY("Break of a quiet day", null);

  private static final LocalTime LAST_HOUR = LocalTime.of(14, 15);
  private static final byte UP = 1;
  private static final byte DOWN = -1;

  private final String label;
  private final SetupFamily family;

  /**
   * @param label name shown to the trader
   * @param family the shared entry rule, or {@code null} for one of its own
   */
  IndexSetup(String label, SetupFamily family) {
    this.label = label;
    this.family = family;
  }

  /** Name shown to the trader. */
  String label() {
    return label;
  }

  /** The kinds that make sense for a trade type and a candle length. */
  static Set<IndexSetup> fitting(PaperType type, CandleInterval interval) {
    EnumSet<IndexSetup> all =
        EnumSet.of(PULLBACK, BREAKOUT, TREND_TURN, EXTREME, FAILED_BREAK, DIP);
    if (interval == CandleInterval.D1) {
      all.addAll(EnumSet.of(TREND_SIDE, RUN_OF_DAYS, QUIET_DAY));
      return all;
    }
    all.add(DAY_BEFORE);
    if (interval != CandleInterval.H1) {
      all.add(DAY_PUSH);
    }
    if (type != PaperType.SWING) {
      all.add(OPENING_RANGE);
      all.add(GAP);
    }
    if (type == PaperType.INTRADAY) {
      all.add(LATE_MOVE);
    }
    return all;
  }

  /** The values the search tries. */
  List<Map<String, Integer>> grid(CandleInterval interval) {
    if (family != null) {
      return SetupRules.grid(family);
    }
    return switch (this) {
      case OPENING_RANGE ->
          interval == CandleInterval.H1
              ? List.of(Map.of("minutes", 60))
              : List.of(Map.of("minutes", 15), Map.of("minutes", 30), Map.of("minutes", 60));
      case GAP ->
          List.of(
              Map.of("percent", 30, "back", 1),
              Map.of("percent", 30, "back", 0),
              Map.of("percent", 60, "back", 1),
              Map.of("percent", 60, "back", 0));
      case LATE_MOVE -> List.of(Map.of("percent", 30), Map.of("percent", 60));
      case TREND_SIDE -> List.of(Map.of("days", 20), Map.of("days", 50), Map.of("days", 100));
      case RUN_OF_DAYS ->
          List.of(
              Map.of("run", 2, "trend", 50),
              Map.of("run", 3, "trend", 50),
              Map.of("run", 2, "trend", 200),
              Map.of("run", 3, "trend", 200));
      case QUIET_DAY -> List.of(Map.of("days", 4), Map.of("days", 7));
      default -> List.of(Map.of());
    };
  }

  /**
   * The signal of every candle, known at its close.
   *
   * @param params values of the rule
   * @param s the candles
   * @return {@code 1} for a rise, {@code -1} for a fall, {@code 0} for none
   */
  byte[] signals(Map<String, Integer> params, IndexSeries s) {
    if (family != null) {
      return SetupRules.signals(family, params, s.indicators());
    }
    byte[] out = new byte[s.size()];
    switch (this) {
      case DAY_PUSH -> dayPush(s, out);
      case OPENING_RANGE -> openingRange(params.get("minutes"), s, out);
      case DAY_BEFORE -> dayBefore(s, out);
      case GAP -> gap(params.get("percent") / 100.0, params.get("back") == 1, s, out);
      case LATE_MOVE -> lateMove(params.get("percent") / 100.0, s, out);
      case TREND_SIDE -> trendSide(params.get("days"), s, out);
      case RUN_OF_DAYS -> run(params.get("run"), params.get("trend"), s, out);
      case QUIET_DAY -> quietDay(params.get("days"), s, out);
      default -> throw new IllegalStateException("No rule for " + this);
    }
    return out;
  }

  /** The signal of ADR-0198, from the candles of yesterday and today, as live. */
  private static void dayPush(IndexSeries s, byte[] out) {
    for (int i = 0; i < out.length; i++) {
      int first = s.firstOfDay(i);
      if (first == 0) {
        continue;
      }
      Optional<DayPush.Push> push =
          DayPush.judge(
              s.candles().subList(s.firstOfDay(first - 1), i + 1), s.candle(first - 1).close());
      out[i] = push.map(p -> p.side() == Side.BUY ? UP : DOWN).orElse((byte) 0);
    }
  }

  private static void openingRange(int minutes, IndexSeries s, byte[] out) {
    LocalTime rangeEnd = TradingDays.OPEN.plusMinutes(minutes);
    double high = Double.NaN;
    double low = Double.NaN;
    boolean used = false;
    for (int i = 0; i < out.length; i++) {
      Candle c = s.candle(i);
      if (s.firstOfDay(i) == i) {
        high = Double.NEGATIVE_INFINITY;
        low = Double.POSITIVE_INFINITY;
        used = false;
      }
      if (!s.endTime(i).isAfter(rangeEnd)) {
        high = Math.max(high, c.high());
        low = Math.min(low, c.low());
      } else if (!used && high > low) {
        out[i] = c.close() > high ? UP : c.close() < low ? DOWN : 0;
        used = out[i] != 0;
      }
    }
  }

  private static void dayBefore(IndexSeries s, byte[] out) {
    boolean used = false;
    for (int i = 0; i < out.length; i++) {
      used = s.firstOfDay(i) != i && used;
      Candle before = s.dayBefore(i);
      if (!used && before != null) {
        double close = s.candle(i).close();
        out[i] = close > before.high() ? UP : close < before.low() ? DOWN : 0;
        used = out[i] != 0;
      }
    }
  }

  private static void gap(double share, boolean back, IndexSeries s, byte[] out) {
    for (int i = 0; i < out.length; i++) {
      Candle before = s.dayBefore(i);
      if (s.firstOfDay(i) != i || before == null || Double.isNaN(s.usualDay(i))) {
        continue;
      }
      double gap = s.candle(i).open() - before.close();
      if (Math.abs(gap) >= share * s.usualDay(i)) {
        out[i] = gap > 0 == back ? DOWN : UP;
      }
    }
  }

  private static void lateMove(double share, IndexSeries s, byte[] out) {
    for (int i = 1; i < out.length; i++) {
      Candle before = s.dayBefore(i);
      boolean first =
          !s.endTime(i).isBefore(LAST_HOUR)
              && s.firstOfDay(i) != i
              && s.endTime(i - 1).isBefore(LAST_HOUR);
      if (first && before != null && !Double.isNaN(s.usualDay(i))) {
        double move = s.candle(i).close() - before.close();
        out[i] = Math.abs(move) < share * s.usualDay(i) ? 0 : move > 0 ? UP : DOWN;
      }
    }
  }

  private static void trendSide(int days, IndexSeries s, byte[] out) {
    double sum = 0;
    for (int i = 0; i < out.length; i++) {
      sum += s.candle(i).close() - (i >= days ? s.candle(i - days).close() : 0);
      if (i >= days - 1) {
        out[i] = (byte) Math.signum(s.candle(i).close() - sum / days);
      }
    }
  }

  private static void run(int length, int trend, IndexSeries s, byte[] out) {
    double[] average = s.indicators().ema(trend);
    int falls = 0;
    int rises = 0;
    for (int i = 1; i < out.length; i++) {
      double change = s.candle(i).close() - s.candle(i - 1).close();
      falls = change < 0 ? falls + 1 : 0;
      rises = change > 0 ? rises + 1 : 0;
      if (Double.isNaN(average[i])) {
        continue;
      }
      if (falls >= length && s.candle(i).close() > average[i]) {
        out[i] = UP;
      } else if (rises >= length && s.candle(i).close() < average[i]) {
        out[i] = DOWN;
      }
    }
  }

  private static void quietDay(int days, IndexSeries s, byte[] out) {
    for (int i = days; i < out.length; i++) {
      Candle quiet = s.candle(i - 1);
      double size = quiet.high() - quiet.low();
      boolean quietest = true;
      for (int k = i - days; k < i - 1; k++) {
        quietest &= s.candle(k).high() - s.candle(k).low() > size;
      }
      double close = s.candle(i).close();
      out[i] = !quietest ? 0 : close > quiet.high() ? UP : close < quiet.low() ? DOWN : 0;
    }
  }

  /** When it trades, in plain words. */
  String words(Map<String, Integer> p, CandleInterval interval) {
    String mirrored = " The opposite for a fall.";
    return switch (this) {
      case PULLBACK ->
          "In a rising trend (average of %d candles above that of %d) the price dips to the faster average and closes back above it."
                  .formatted(p.get("fast"), p.get("slow"))
              + mirrored;
      case BREAKOUT ->
          "First close above the highest price of the last %d candles, above the average of %d."
                  .formatted(p.get("lookback"), p.get("trend"))
              + mirrored;
      case TREND_TURN ->
          "The average of %d candles crosses above that of %d."
                  .formatted(p.get("fast"), p.get("slow"))
              + mirrored;
      case EXTREME ->
          "After a sharp fall the price recovers: RSI comes back above %d."
                  .formatted(p.get("level"))
              + mirrored;
      case FAILED_BREAK ->
          "The price drops below the lowest price of the last %d candles and closes back above it."
                  .formatted(p.get("lookback"))
              + mirrored;
      case DIP ->
          "Above the average of %d candles, a short dip ends: RSI comes back above %d."
                  .formatted(p.get("trend"), p.get("level"))
              + mirrored;
      case DAY_PUSH ->
          "The price is above yesterday's close and breaks the high of the last 30 minutes, or dips and turns back up."
              + mirrored;
      case OPENING_RANGE ->
          "First close above the high of the day's first %d minutes.".formatted(p.get("minutes"))
              + mirrored;
      case DAY_BEFORE -> "First close of the day above yesterday's high." + mirrored;
      case GAP ->
          "The day opens at least %d%% of a usual day's move above yesterday's close: trades %s."
                  .formatted(
                      p.get("percent"), p.get("back") == 1 ? "the fall back" : "the rise going on")
              + " The opposite below it.";
      case LATE_MOVE ->
          "At 14:15 the price is at least %d%% of a usual day's move above yesterday's close."
                  .formatted(p.get("percent"))
              + mirrored;
      case TREND_SIDE ->
          "Whenever no trade runs: for a rise above the %d-day average, for a fall below it."
              .formatted(p.get("days"));
      case RUN_OF_DAYS ->
          "%d falling days in a row while the price is above its %d-day average."
                  .formatted(p.get("run"), p.get("trend"))
              + mirrored;
      case QUIET_DAY ->
          "A day closes above the high of the quietest day of the last %d.".formatted(p.get("days"))
              + mirrored;
    };
  }

  /** The values as one text, for example {@code fast=9,slow=21}. */
  static String write(Map<String, Integer> params) {
    return params.entrySet().stream()
        .sorted(Map.Entry.comparingByKey())
        .map(e -> e.getKey() + "=" + e.getValue())
        .collect(Collectors.joining(","));
  }

  /** Reads what {@link #write} wrote. */
  static Map<String, Integer> read(String text) {
    return text.isEmpty()
        ? Map.of()
        : java.util.Arrays.stream(text.split(","))
            .map(v -> v.split("="))
            .collect(Collectors.toMap(v -> v[0], v -> Integer.valueOf(v[1])));
  }
}
