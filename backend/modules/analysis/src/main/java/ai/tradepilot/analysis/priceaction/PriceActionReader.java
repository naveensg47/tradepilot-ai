package ai.tradepilot.analysis.priceaction;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads a chart the way a discretionary price action trader does (ADR-0035), at the close of the
 * last candle in the list:
 *
 * <ol>
 *   <li><b>Swing points</b>: a candle whose high (low) is above (below) the two candles on each
 *       side. The last two swing highs and lows give the structure: rising, falling or sideways.
 *   <li><b>Key levels</b>: yesterday's high and low, today's high and low so far, major swing
 *       points (five candles each side) and round numbers. Stops and pending orders cluster there.
 *   <li><b>Candle shape</b>: engulfing, rejection wick, momentum candle, inside bar.
 *   <li><b>Setup</b>, first match wins: liquidity sweep and reclaim, break and retest, momentum
 *       break, trend continuation. Each comes with the price that proves it wrong (the stop) and
 *       the next strong level in its way (the target).
 * </ol>
 *
 * <p>Distances are measured in the average candle range (ATR 14), so the same rules work for gold
 * and Bitcoin and on any candle size. If buy and sell setups appear together the chart is undecided
 * and no setup is returned. Pure logic, safe to call from many threads.
 */
@Component
public class PriceActionReader {

  private static final Logger log = LoggerFactory.getLogger(PriceActionReader.class);

  /** Fewest candles worth reading. */
  public static final int MIN_CANDLES = 40;

  /** Candles each side of a minor swing point. */
  static final int MINOR_SWING = 2;

  /** Candles each side of a major swing point (a key level). */
  static final int MAJOR_SWING = 5;

  /** How far back major swing points count as key levels. */
  static final int LEVEL_LOOKBACK = 150;

  /** Stop buffer beyond the wick or level, in ATR. */
  static final double STOP_BUFFER_ATR = 0.1;

  /** Deepest poke through a level that still counts as a sweep, in ATR. */
  static final double MAX_SWEEP_ATR = 1.5;

  /** How close to the broken level a retest must come, in ATR. */
  static final double RETEST_ZONE_ATR = 0.3;

  /** Body of a momentum candle, in ATR (the ATR includes wicks, so 0.8 is already a big body). */
  static final double MOMENTUM_BODY_ATR = 0.8;

  /** Candles of the pullback itself, signal candle included: the continuation stop goes beyond. */
  static final int PULLBACK_CANDLES = 3;

  /** Smallest pullback before a continuation entry, in ATR. */
  static final double MIN_PULLBACK_ATR = 0.8;

  /** A momentum break further than this beyond its level is chasing, in ATR. */
  static final double MAX_CHASE_ATR = 1.5;

  /** Levels closer together than this are one level, in ATR. */
  static final double MERGE_ATR = 0.15;

  /** A target must be at least this far beyond the entry, in ATR. */
  static final double MIN_TARGET_ATR = 0.3;

  /** Levels listed on each side in the read. */
  static final int LEVELS_SHOWN = 3;

  /**
   * Reads the chart at the last candle.
   *
   * @param candles closed candles of one instrument and size, oldest first
   * @return the read; {@link PriceActionRead#empty()} with fewer than {@link #MIN_CANDLES}
   */
  public PriceActionRead read(List<Candle> candles) {
    if (candles.size() < MIN_CANDLES) {
      return PriceActionRead.empty();
    }
    Chart chart = new Chart(candles);
    if (chart.atr <= 0) {
      return PriceActionRead.empty();
    }
    MarketStructure structure = chart.structure();
    CandleSignal signal = chart.signal(chart.last);
    List<KeyLevel> levels = chart.levels();
    double close = chart.close[chart.last];
    List<KeyLevel> above =
        levels.stream()
            .filter(l -> l.price() > close)
            .sorted(Comparator.comparingDouble(KeyLevel::price))
            .limit(LEVELS_SHOWN)
            .toList();
    List<KeyLevel> below =
        levels.stream()
            .filter(l -> l.price() < close)
            .sorted(Comparator.comparingDouble(KeyLevel::price).reversed())
            .limit(LEVELS_SHOWN)
            .toList();
    Optional<PriceActionSetup> setup = chart.setup(structure, signal, levels);
    setup.ifPresent(s ->
        log.debug(
            "{} price action {} {}: {}",
            candles.getLast().symbol(),
            s.direction(),
            s.kind(),
            s.reason()));
    return new PriceActionRead(structure, signal, above, below, chart.atr, setup);
  }

  /**
   * Reads only the structure, for a bigger candle size shown as context.
   *
   * @param candles closed candles, oldest first
   * @return the structure, or {@link MarketStructure#unknown()} with too few candles
   */
  public MarketStructure structureOf(List<Candle> candles) {
    if (candles.size() < MIN_CANDLES) {
      return MarketStructure.unknown();
    }
    return new Chart(candles).structure();
  }

  /** The candles as arrays, with the rules that read them. */
  private static final class Chart {
    private final List<Candle> candles;
    private final double[] open;
    private final double[] high;
    private final double[] low;
    private final double[] close;
    private final int last;
    private final double atr;

    /** Copies the prices and computes the ATR at the last candle. */
    Chart(List<Candle> candles) {
      this.candles = candles;
      int n = candles.size();
      open = new double[n];
      high = new double[n];
      low = new double[n];
      close = new double[n];
      for (int i = 0; i < n; i++) {
        Candle c = candles.get(i);
        open[i] = c.open().doubleValue();
        high[i] = c.high().doubleValue();
        low[i] = c.low().doubleValue();
        close[i] = c.close().doubleValue();
      }
      last = n - 1;
      atr = atr(14);
    }

    /** Wilder's average true range over the given period, at the last candle. */
    private double atr(int period) {
      double value = 0;
      for (int i = 1; i <= last; i++) {
        double tr =
            Math.max(
                high[i] - low[i],
                Math.max(Math.abs(high[i] - close[i - 1]), Math.abs(low[i] - close[i - 1])));
        value = i <= period ? value + tr / period : (value * (period - 1) + tr) / period;
      }
      return value;
    }

    // ---- Structure ----------------------------------------------------------------------

    /** {@code true} when candle i is a swing high with {@code side} candles on each side. */
    private boolean swingHigh(int i, int side, int upTo) {
      if (i - side < 0 || i + side > upTo) {
        return false;
      }
      for (int k = i - side; k <= i + side; k++) {
        if (k != i && (k < i ? high[k] >= high[i] : high[k] > high[i])) {
          return false;
        }
      }
      return true;
    }

    /** {@code true} when candle i is a swing low with {@code side} candles on each side. */
    private boolean swingLow(int i, int side, int upTo) {
      if (i - side < 0 || i + side > upTo) {
        return false;
      }
      for (int k = i - side; k <= i + side; k++) {
        if (k != i && (k < i ? low[k] <= low[i] : low[k] < low[i])) {
          return false;
        }
      }
      return true;
    }

    /**
     * The structure from the last two minor swing highs and lows confirmed before the last candle,
     * and what the last candle's close did to it.
     */
    MarketStructure structure() {
      int upTo = last - 1;
      List<Double> highs = new ArrayList<>(2);
      List<Double> lows = new ArrayList<>(2);
      for (int i = upTo - MINOR_SWING; i >= 0 && (highs.size() < 2 || lows.size() < 2); i--) {
        if (highs.size() < 2 && swingHigh(i, MINOR_SWING, upTo)) {
          highs.add(high[i]);
        }
        if (lows.size() < 2 && swingLow(i, MINOR_SWING, upTo)) {
          lows.add(low[i]);
        }
      }
      if (highs.size() < 2 || lows.size() < 2) {
        return MarketStructure.unknown();
      }
      double h2 = highs.get(0);
      double h1 = highs.get(1);
      double l2 = lows.get(0);
      double l1 = lows.get(1);
      Structure trend =
          h2 > h1 && l2 > l1
              ? Structure.UP
              : h2 < h1 && l2 < l1 ? Structure.DOWN : Structure.SIDEWAYS;
      StructureBreak brk = StructureBreak.NONE;
      if (close[last] > h2 && close[last - 1] <= h2) {
        brk = trend == Structure.DOWN ? StructureBreak.TURN_UP : StructureBreak.BREAK_UP;
      } else if (close[last] < l2 && close[last - 1] >= l2) {
        brk = trend == Structure.UP ? StructureBreak.TURN_DOWN : StructureBreak.BREAK_DOWN;
      }
      return new MarketStructure(trend, brk, h2, l2);
    }

    // ---- Candle shape -------------------------------------------------------------------

    /** The shape of candle i, read with candle i - 1. */
    CandleSignal signal(int i) {
      double range = high[i] - low[i];
      if (range <= 0 || i < 1) {
        return CandleSignal.NONE;
      }
      double body = Math.abs(close[i] - open[i]);
      double prevBody = Math.abs(close[i - 1] - open[i - 1]);
      boolean green = close[i] > open[i];
      boolean red = close[i] < open[i];
      boolean prevGreen = close[i - 1] > open[i - 1];
      boolean prevRed = close[i - 1] < open[i - 1];
      if (green
          && prevRed
          && close[i] >= open[i - 1]
          && open[i] <= close[i - 1]
          && body > prevBody) {
        return CandleSignal.BULLISH_ENGULFING;
      }
      if (red
          && prevGreen
          && close[i] <= open[i - 1]
          && open[i] >= close[i - 1]
          && body > prevBody) {
        return CandleSignal.BEARISH_ENGULFING;
      }
      double lowerWick = Math.min(open[i], close[i]) - low[i];
      double upperWick = high[i] - Math.max(open[i], close[i]);
      if (lowerWick >= 2 * body && lowerWick >= 0.5 * range && close[i] >= low[i] + 0.6 * range) {
        return CandleSignal.BULLISH_REJECTION;
      }
      if (upperWick >= 2 * body && upperWick >= 0.5 * range && close[i] <= low[i] + 0.4 * range) {
        return CandleSignal.BEARISH_REJECTION;
      }
      if (body >= MOMENTUM_BODY_ATR * atr && body >= 0.7 * range) {
        return green ? CandleSignal.BULLISH_MOMENTUM : CandleSignal.BEARISH_MOMENTUM;
      }
      if (high[i] <= high[i - 1] && low[i] >= low[i - 1]) {
        return CandleSignal.INSIDE_BAR;
      }
      return CandleSignal.NONE;
    }

    // ---- Key levels ---------------------------------------------------------------------

    /**
     * Key levels known before the last candle: yesterday's and today's high and low (UTC days),
     * major swing points and the two round numbers around the close. Levels within {@link
     * #MERGE_ATR} of a stronger one are dropped.
     */
    List<KeyLevel> levels() {
      List<KeyLevel> levels = new ArrayList<>();
      LocalDate today = day(last);
      LocalDate yesterday = null;
      double dayHigh = Double.NEGATIVE_INFINITY;
      double dayLow = Double.POSITIVE_INFINITY;
      double todayHigh = Double.NEGATIVE_INFINITY;
      double todayLow = Double.POSITIVE_INFINITY;
      int todayCount = 0;
      for (int i = last - 1; i >= 0; i--) {
        LocalDate d = day(i);
        if (d.equals(today)) {
          todayHigh = Math.max(todayHigh, high[i]);
          todayLow = Math.min(todayLow, low[i]);
          todayCount++;
        } else if (yesterday == null || d.equals(yesterday)) {
          yesterday = d;
          dayHigh = Math.max(dayHigh, high[i]);
          dayLow = Math.min(dayLow, low[i]);
        } else {
          break;
        }
      }
      if (yesterday != null) {
        levels.add(new KeyLevel(dayHigh, LevelKind.PREVIOUS_DAY_HIGH));
        levels.add(new KeyLevel(dayLow, LevelKind.PREVIOUS_DAY_LOW));
      }
      if (todayCount >= 3) {
        levels.add(new KeyLevel(todayHigh, LevelKind.TODAY_HIGH));
        levels.add(new KeyLevel(todayLow, LevelKind.TODAY_LOW));
      }
      int upTo = last - 1;
      for (int i = upTo - MAJOR_SWING; i >= Math.max(0, last - LEVEL_LOOKBACK); i--) {
        if (swingHigh(i, MAJOR_SWING, upTo)) {
          levels.add(new KeyLevel(high[i], LevelKind.SWING_HIGH));
        }
        if (swingLow(i, MAJOR_SWING, upTo)) {
          levels.add(new KeyLevel(low[i], LevelKind.SWING_LOW));
        }
      }
      double step = roundStep(close[last]);
      if (step > 0) {
        double below = Math.floor(close[last] / step) * step;
        levels.add(new KeyLevel(below, LevelKind.ROUND_NUMBER));
        levels.add(new KeyLevel(below + step, LevelKind.ROUND_NUMBER));
      }
      return merge(levels);
    }

    /** Keeps the first of levels closer than {@link #MERGE_ATR}; the list is in strength order. */
    private List<KeyLevel> merge(List<KeyLevel> levels) {
      List<KeyLevel> kept = new ArrayList<>(levels.size());
      for (KeyLevel l : levels) {
        boolean near =
            kept.stream().anyMatch(k -> Math.abs(k.price() - l.price()) < MERGE_ATR * atr);
        if (!near) {
          kept.add(l);
        }
      }
      return kept;
    }

    /** UTC day of candle i. */
    private LocalDate day(int i) {
      return LocalDate.ofInstant(candles.get(i).openTime(), ZoneOffset.UTC);
    }

    // ---- Setups -------------------------------------------------------------------------

    /** Looks for each setup both ways; returns nothing when buy and sell setups clash. */
    Optional<PriceActionSetup> setup(
        MarketStructure structure, CandleSignal signal, List<KeyLevel> levels) {
      List<KeyLevel> strong = levels.stream().filter(l -> l.kind().strong()).toList();
      Optional<PriceActionSetup> buy = find(Direction.LONG, structure, signal, strong);
      Optional<PriceActionSetup> sell = find(Direction.SHORT, structure, signal, strong);
      if (buy.isPresent() && sell.isPresent()) {
        log.debug("Price action shows both a buy and a sell; standing aside");
        return Optional.empty();
      }
      return buy.isPresent() ? buy : sell;
    }

    /** The first setup in one direction, in the order of {@link PriceActionSetupKind}. */
    private Optional<PriceActionSetup> find(
        Direction d, MarketStructure structure, CandleSignal signal, List<KeyLevel> strong) {
      Optional<PriceActionSetup> found = sweep(d, signal, strong);
      if (found.isEmpty()) {
        found = retest(d, signal, strong);
      }
      if (found.isEmpty()) {
        found = momentum(d, structure, signal, strong);
      }
      if (found.isEmpty()) {
        found = continuation(d, structure, signal, strong);
      }
      return found;
    }

    /**
     * Liquidity sweep and reclaim: the last candle poked below a low-type level (above a high-type
     * level for a sell) by at most {@link #MAX_SWEEP_ATR}, closed back on the other side, and
     * showed rejection (a long wick or an engulfing body).
     */
    private Optional<PriceActionSetup> sweep(
        Direction d, CandleSignal signal, List<KeyLevel> strong) {
      boolean isLong = d == Direction.LONG;
      double range = high[last] - low[last];
      double wick =
          isLong
              ? Math.min(open[last], close[last]) - low[last]
              : high[last] - Math.max(open[last], close[last]);
      boolean shaped = (isLong ? signal.bullish() : signal.bearish()) && signal != momentumOf(d);
      boolean turned = isLong ? close[last] > open[last] : close[last] < open[last];
      boolean rejected = shaped || (range > 0 && wick >= 0.4 * range && turned);
      if (!rejected) {
        return Optional.empty();
      }
      for (KeyLevel level : nearestFirst(strong, close[last])) {
        if (level.kind().high() == isLong) {
          continue;
        }
        double p = level.price();
        double poke = isLong ? p - low[last] : high[last] - p;
        boolean reclaimed = isLong ? close[last] > p : close[last] < p;
        if (poke > 0 && poke <= MAX_SWEEP_ATR * atr && reclaimed) {
          double stop = isLong ? low[last] - buffer() : high[last] + buffer();
          return Optional.of(
              new PriceActionSetup(
                  d,
                  PriceActionSetupKind.LIQUIDITY_SWEEP,
                  stop,
                  target(d, strong),
                  true,
                  fmt(
                      "Liquidity grab: price ran %s %s, took the stops there and closed back %s;"
                          + " %s",
                      isLong ? "under" : "over",
                      level.plain(),
                      isLong ? "above" : "below",
                      signal == CandleSignal.NONE
                          ? "a long wick shows the rejection"
                          : signal.plain())));
        }
      }
      return Optional.empty();
    }

    /**
     * Break and retest: between 2 and 12 candles ago price closed through a level, has held beyond
     * it since, and the last candle came back to it (within {@link #RETEST_ZONE_ATR}) and closed
     * away from it in the break's direction.
     */
    private Optional<PriceActionSetup> retest(
        Direction d, CandleSignal signal, List<KeyLevel> strong) {
      boolean isLong = d == Direction.LONG;
      boolean turned =
          isLong
              ? close[last] > open[last] || signal.bullish()
              : close[last] < open[last] || signal.bearish();
      if (!turned) {
        return Optional.empty();
      }
      for (KeyLevel level : nearestFirst(strong, close[last])) {
        double p = level.price();
        boolean touched =
            isLong
                ? low[last] <= p + RETEST_ZONE_ATR * atr && close[last] > p
                : high[last] >= p - RETEST_ZONE_ATR * atr && close[last] < p;
        if (!touched) {
          continue;
        }
        for (int k = last - 2; k >= Math.max(1, last - 12); k--) {
          boolean brokeHere =
              isLong ? close[k] > p && close[k - 1] <= p : close[k] < p && close[k - 1] >= p;
          if (!brokeHere) {
            continue;
          }
          if (held(isLong, p, k, last - 1)) {
            double extreme = isLong ? Math.min(low[last], p) : Math.max(high[last], p);
            double stop = isLong ? extreme - buffer() : extreme + buffer();
            return Optional.of(
                new PriceActionSetup(
                    d,
                    PriceActionSetupKind.BREAK_RETEST,
                    stop,
                    target(d, strong),
                    false,
                    fmt(
                        "Break and retest: price broke %s %s, came back to test it and it held as"
                            + " %s",
                        isLong ? "above" : "below",
                        level.plain(),
                        isLong ? "support" : "resistance")));
          }
          break;
        }
      }
      return Optional.empty();
    }

    /** {@code true} when every close from {@code from} to {@code to} stayed beyond the level. */
    private boolean held(boolean isLong, double level, int from, int to) {
      double slack = 0.25 * atr;
      for (int k = from; k <= to; k++) {
        if (isLong ? close[k] < level - slack : close[k] > level + slack) {
          return false;
        }
      }
      return true;
    }

    /**
     * Momentum break: a momentum candle closed through a strong level (or the last swing point)
     * that the candle before had not passed, and is not more than {@link #MAX_CHASE_ATR} beyond it.
     * The stop goes beyond the middle of the momentum candle.
     */
    private Optional<PriceActionSetup> momentum(
        Direction d, MarketStructure structure, CandleSignal signal, List<KeyLevel> strong) {
      boolean isLong = d == Direction.LONG;
      if (signal != momentumOf(d)) {
        return Optional.empty();
      }
      KeyLevel broken = null;
      for (KeyLevel level : strong) {
        double p = level.price();
        boolean through =
            isLong
                ? close[last - 1] <= p && close[last] > p
                : close[last - 1] >= p && close[last] < p;
        if (through && Math.abs(close[last] - p) <= MAX_CHASE_ATR * atr) {
          broken = level;
          break;
        }
      }
      boolean structural = isLong ? structure.lastBreak().up() : structure.lastBreak().down();
      if (broken == null && !structural) {
        return Optional.empty();
      }
      double middle = (high[last] + low[last]) / 2;
      double stop = isLong ? middle - buffer() : middle + buffer();
      boolean turn =
          structure.lastBreak() == (isLong ? StructureBreak.TURN_UP : StructureBreak.TURN_DOWN);
      String what = broken != null ? broken.plain() : "the last swing " + (isLong ? "high" : "low");
      return Optional.of(
          new PriceActionSetup(
              d,
              PriceActionSetupKind.MOMENTUM_BREAK,
              stop,
              target(d, strong),
              turn,
              fmt(
                  "Momentum break: a big %s candle closed %s %s%s",
                  isLong ? "green" : "red",
                  isLong ? "above" : "below",
                  what,
                  turn ? ", turning the structure" : "")));
    }

    /**
     * Trend continuation: the structure goes the trade's way, price pulled back at least {@link
     * #MIN_PULLBACK_ATR} over the last six candles without breaking the last swing point, and the
     * last candle is an engulfing or rejection candle in the trend's direction.
     */
    private Optional<PriceActionSetup> continuation(
        Direction d, MarketStructure structure, CandleSignal signal, List<KeyLevel> strong) {
      boolean isLong = d == Direction.LONG;
      if (structure.trend() != (isLong ? Structure.UP : Structure.DOWN)) {
        return Optional.empty();
      }
      boolean trigger =
          isLong
              ? signal == CandleSignal.BULLISH_ENGULFING || signal == CandleSignal.BULLISH_REJECTION
              : signal == CandleSignal.BEARISH_ENGULFING
                  || signal == CandleSignal.BEARISH_REJECTION;
      if (!trigger) {
        return Optional.empty();
      }
      int from = Math.max(0, last - 6);
      double peak = Double.NEGATIVE_INFINITY;
      double trough = Double.POSITIVE_INFINITY;
      for (int k = from; k <= last; k++) {
        peak = Math.max(peak, high[k]);
        trough = Math.min(trough, low[k]);
      }
      double pullback = peak - trough;
      double swing = isLong ? structure.lastSwingLow() : structure.lastSwingHigh();
      boolean heldSwing = isLong ? trough > swing : peak < swing;
      boolean notAtExtreme = isLong ? close[last] < peak : close[last] > trough;
      if (pullback < MIN_PULLBACK_ATR * atr || !heldSwing || !notAtExtreme) {
        return Optional.empty();
      }
      // The stop sits beyond the pullback itself (the last few candles), not the whole leg.
      double pullbackEnd = isLong ? lowest(PULLBACK_CANDLES) : highest(PULLBACK_CANDLES);
      double stop = isLong ? pullbackEnd - buffer() : pullbackEnd + buffer();
      return Optional.of(
          new PriceActionSetup(
              d,
              PriceActionSetupKind.TREND_CONTINUATION,
              stop,
              target(d, strong),
              false,
              fmt(
                  "Trend continuation: in a %s market price pulled back %s points and a %s candle"
                      + " says the pullback is over",
                  isLong ? "rising" : "falling",
                  PriceText.of(pullback),
                  isLong ? "buyers'" : "sellers'")));
    }

    /** Lowest low of the last {@code n} candles. */
    private double lowest(int n) {
      double v = Double.POSITIVE_INFINITY;
      for (int k = Math.max(0, last - n + 1); k <= last; k++) {
        v = Math.min(v, low[k]);
      }
      return v;
    }

    /** Highest high of the last {@code n} candles. */
    private double highest(int n) {
      double v = Double.NEGATIVE_INFINITY;
      for (int k = Math.max(0, last - n + 1); k <= last; k++) {
        v = Math.max(v, high[k]);
      }
      return v;
    }

    /** The next strong level at least {@link #MIN_TARGET_ATR} beyond the close, or 0. */
    private double target(Direction d, List<KeyLevel> strong) {
      double c = close[last];
      double min = MIN_TARGET_ATR * atr;
      return d == Direction.LONG
          ? strong.stream().mapToDouble(KeyLevel::price).filter(p -> p >= c + min).min().orElse(0)
          : strong.stream().mapToDouble(KeyLevel::price).filter(p -> p <= c - min).max().orElse(0);
    }

    /** Levels sorted by distance from a price. */
    private static List<KeyLevel> nearestFirst(List<KeyLevel> levels, double price) {
      return levels.stream()
          .sorted(Comparator.comparingDouble(l -> Math.abs(l.price() - price)))
          .toList();
    }

    /** The stop buffer in price. */
    private double buffer() {
      return STOP_BUFFER_ATR * atr;
    }
  }

  /** The momentum signal of a direction. */
  private static CandleSignal momentumOf(Direction d) {
    return d == Direction.LONG ? CandleSignal.BULLISH_MOMENTUM : CandleSignal.BEARISH_MOMENTUM;
  }

  /**
   * Spacing of round numbers near a price: about half a percent, rounded to 1, 2, 2.5 or 5 times a
   * power of ten (gold near 4,200 gives 20, Bitcoin near 95,000 gives 500).
   *
   * @param price the price
   * @return the spacing, or 0 for a non-positive price
   */
  static double roundStep(double price) {
    if (price <= 0) {
      return 0;
    }
    double raw = price * 0.005;
    double power = Math.pow(10, Math.floor(Math.log10(raw)));
    double unit = raw / power;
    double nice = unit < 1.5 ? 1 : unit < 2.25 ? 2 : unit < 3.75 ? 2.5 : unit < 7.5 ? 5 : 10;
    return nice * power;
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String fmt(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
