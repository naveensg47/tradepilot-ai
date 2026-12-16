package ai.tradepilot.signal.openingbell;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;

/**
 * Reads one market open on 5 minute candles (ADR-0074). Pure logic, no I/O and no memory: the same
 * candles always give the same answer, so a restart never fires a setup twice or misses one.
 *
 * <ul>
 *   <li><b>Opening range</b>: the high and low of the candles in the first minutes after the open.
 *   <li><b>Breakout</b>: the first candle after the range that closes beyond it by a buffer (a
 *       share of the range's height) with a strong body in the breakout's direction. Suggested
 *       plan: entry at the close, stop at the range's middle, targets one and two range heights
 *       beyond the range.
 *   <li><b>Fake-out</b>: a candle that closes back inside the range with a strong body after its
 *       own wick, or the candle before it, went beyond the range. Trade back the other way: stop
 *       just past the furthest point reached, targets the range's middle and then its far side.
 * </ul>
 *
 * <p>Each kind fires once per side and open: only the first candle that qualifies counts.
 */
public final class OpeningRangeReader {

  private static final BigDecimal TWO = BigDecimal.TWO;
  private static final BigDecimal HALF = new BigDecimal("0.5");

  /** Not instantiable. */
  private OpeningRangeReader() {}

  /**
   * The setup made by the newest candle of the window, if any.
   *
   * @param session the open's name
   * @param opensAt when the market opened
   * @param range the opening range's candles, oldest first (not empty)
   * @param window the candles after the range up to now, oldest first; the newest is judged
   * @param settings buffer and body rules
   * @return the setup, or empty
   */
  public static Optional<OpeningBellSetup> read(
      String session,
      Instant opensAt,
      List<Candle> range,
      List<Candle> window,
      OpeningBellSettings settings) {
    if (range.isEmpty() || window.isEmpty()) {
      return Optional.empty();
    }
    BigDecimal high = range.stream().map(Candle::high).reduce(BigDecimal::max).orElseThrow();
    BigDecimal low = range.stream().map(Candle::low).reduce(BigDecimal::min).orElseThrow();
    if (high.compareTo(low) <= 0) {
      return Optional.empty();
    }
    int last = window.size() - 1;
    for (Direction d : Direction.values()) {
      if (breakout(d, window, last, high, low, settings)
          && noEarlier(i -> breakout(d, window, i, high, low, settings), last)) {
        return Optional.of(breakoutPlan(session, opensAt, d, window.get(last), high, low));
      }
    }
    for (Direction d : Direction.values()) {
      if (fakeout(d, window, last, high, low, settings)
          && noEarlier(i -> fakeout(d, window, i, high, low, settings), last)) {
        return Optional.of(fakeoutPlan(session, opensAt, d, window, high, low, settings));
      }
    }
    return Optional.empty();
  }

  /**
   * The opening range's high and low.
   *
   * @param range the range's candles
   * @return {@code [high, low]}, or empty for no candles
   */
  public static Optional<BigDecimal[]> bounds(List<Candle> range) {
    if (range.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        new BigDecimal[] {
          range.stream().map(Candle::high).reduce(BigDecimal::max).orElseThrow(),
          range.stream().map(Candle::low).reduce(BigDecimal::min).orElseThrow()
        });
  }

  /** {@code true} when no candle before {@code last} satisfies the test. */
  private static boolean noEarlier(IntPredicate test, int last) {
    for (int i = 0; i < last; i++) {
      if (test.test(i)) {
        return false;
      }
    }
    return true;
  }

  /** Candle i closes beyond the range by the buffer, with a strong body in direction d. */
  private static boolean breakout(
      Direction d,
      List<Candle> w,
      int i,
      BigDecimal high,
      BigDecimal low,
      OpeningBellSettings s) {
    Candle c = w.get(i);
    BigDecimal buffer = high.subtract(low).multiply(s.breakoutBuffer());
    boolean beyond =
        d == Direction.LONG
            ? c.close().compareTo(high.add(buffer)) > 0
            : c.close().compareTo(low.subtract(buffer)) < 0;
    return beyond && strongBody(d, c, s);
  }

  /**
   * Candle i closes back inside the range with a strong body in direction d, after its own wick or
   * the previous candle went beyond the range on the other side.
   */
  private static boolean fakeout(
      Direction d,
      List<Candle> w,
      int i,
      BigDecimal high,
      BigDecimal low,
      OpeningBellSettings s) {
    Candle c = w.get(i);
    boolean inside = c.close().compareTo(high) < 0 && c.close().compareTo(low) > 0;
    if (!inside || !strongBody(d, c, s)) {
      return false;
    }
    Candle before = i > 0 ? w.get(i - 1) : null;
    if (d == Direction.SHORT) {
      return c.high().compareTo(high) > 0 || (before != null && before.close().compareTo(high) > 0);
    }
    return c.low().compareTo(low) < 0 || (before != null && before.close().compareTo(low) < 0);
  }

  /** The candle closed in direction d with a body of at least the minimum share of its range. */
  private static boolean strongBody(Direction d, Candle c, OpeningBellSettings s) {
    BigDecimal body = c.close().subtract(c.open());
    if (body.signum() * d.sign() <= 0) {
      return false;
    }
    BigDecimal span = c.high().subtract(c.low());
    return span.signum() > 0 && body.abs().compareTo(span.multiply(s.minBodyShare())) >= 0;
  }

  /** Breakout plan: stop at the range middle, targets one and two heights beyond the range. */
  private static OpeningBellSetup breakoutPlan(
      String session, Instant opensAt, Direction d, Candle c, BigDecimal high, BigDecimal low) {
    BigDecimal height = high.subtract(low);
    BigDecimal sign = BigDecimal.valueOf(d.sign());
    BigDecimal edge = d == Direction.LONG ? high : low;
    return new OpeningBellSetup(
        session,
        opensAt,
        OpeningBellKind.BREAKOUT,
        d,
        high,
        low,
        c.closeTime(),
        c.close(),
        middle(high, low),
        edge.add(height.multiply(sign)),
        edge.add(height.multiply(TWO).multiply(sign)));
  }

  /** Fake-out plan: stop past the furthest point reached, targets the middle and the far side. */
  private static OpeningBellSetup fakeoutPlan(
      String session,
      Instant opensAt,
      Direction d,
      List<Candle> w,
      BigDecimal high,
      BigDecimal low,
      OpeningBellSettings s) {
    Candle c = w.getLast();
    BigDecimal height = high.subtract(low);
    BigDecimal buffer = height.multiply(s.breakoutBuffer());
    BigDecimal mid = middle(high, low);
    boolean isLong = d == Direction.LONG;
    BigDecimal stop =
        isLong
            ? w.stream().map(Candle::low).reduce(BigDecimal::min).orElseThrow().subtract(buffer)
            : w.stream().map(Candle::high).reduce(BigDecimal::max).orElseThrow().add(buffer);
    // When the close is already past the middle, aim for the far side, then half a height beyond.
    boolean pastMiddle =
        isLong ? c.close().compareTo(mid) >= 0 : c.close().compareTo(mid) <= 0;
    BigDecimal far = isLong ? high : low;
    BigDecimal sign = BigDecimal.valueOf(d.sign());
    return new OpeningBellSetup(
        session,
        opensAt,
        OpeningBellKind.FAKEOUT,
        d,
        high,
        low,
        c.closeTime(),
        c.close(),
        stop,
        pastMiddle ? far : mid,
        pastMiddle ? far.add(height.multiply(HALF).multiply(sign)) : far);
  }

  /** The range's middle. */
  private static BigDecimal middle(BigDecimal high, BigDecimal low) {
    return high.add(low).divide(TWO, Math.max(high.scale(), low.scale()) + 1, RoundingMode.HALF_UP)
        .stripTrailingZeros();
  }
}
