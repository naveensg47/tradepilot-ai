package ai.tradepilot.signal.stops;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.decision.StopPlacement.Placed;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Moves a stop out of the usual stop-hunt zones (ADR-0060). Pure, so every rule is unit-tested.
 *
 * <p>Big players push the price through the obvious places where stops sit, fill against them and
 * let the price snap back. For a buy (a sell is the mirror image):
 *
 * <ol>
 *   <li><b>Buffer:</b> the larger of {@code wickShare} times the average lower wick of the recent
 *       candles and {@code minBufferAtr} average ranges. A stop must sit at least this far past any
 *       level it hides behind.
 *   <li><b>Swing lows:</b> a recent candle low below the entry and within one buffer of the stop is
 *       where many traders put their stops; the stop moves one buffer below the lowest such low.
 *   <li><b>Round numbers:</b> a stop within one buffer of a round number (every {@code roundStep}
 *       points) moves one buffer below it.
 *   <li><b>Cap:</b> the stop moves at most {@code maxShiftAtr} average ranges; it never moves
 *       closer to the entry.
 * </ol>
 */
public final class StopGuard {

  private StopGuard() {}

  /**
   * Places a stop.
   *
   * @param direction the trade's side
   * @param entry entry price
   * @param stop the planned stop, on the losing side of the entry
   * @param atr average candle range
   * @param recent recent entry-chart candles, oldest first
   * @param roundStep round-number spacing in points, or 0 for none
   * @param settings buffer and cap
   * @return the stop to use, with the reason when it moved
   */
  public static Placed place(
      Direction direction,
      double entry,
      double stop,
      double atr,
      List<Candle> recent,
      double roundStep,
      StopGuardSettings settings) {
    int sign = direction.sign();
    if (atr <= 0 || (entry - stop) * sign <= 0) {
      return new Placed(stop, null);
    }
    double buffer = buffer(direction, atr, recent, settings);
    if (buffer <= 0) {
      return new Placed(stop, null);
    }
    List<String> reasons = new ArrayList<>();
    double placed = stop;
    // The swing extreme (lowest low for a buy) among levels sitting right at the stop.
    double swing = Double.NaN;
    for (Candle c : recent) {
      double level = sign > 0 ? c.low().doubleValue() : c.high().doubleValue();
      boolean beforeEntry = (entry - level) * sign > 0;
      if (beforeEntry && Math.abs(level - stop) <= buffer) {
        swing = Double.isNaN(swing) || (swing - level) * sign > 0 ? level : swing;
      }
    }
    if (!Double.isNaN(swing)) {
      placed = further(placed, swing - buffer * sign, sign);
      reasons.add("a recent swing %s at %s".formatted(sign > 0 ? "low" : "high", fmt(swing)));
    }
    if (roundStep > 0) {
      double round = Math.round(placed / roundStep) * roundStep;
      if (Math.abs(placed - round) < buffer && (entry - round) * sign > 0) {
        placed = further(placed, round - buffer * sign, sign);
        reasons.add("the round number " + fmt(round));
      }
    }
    double widest = stop - settings.maxShiftAtr() * atr * sign;
    if ((widest - placed) * sign > 0) {
      placed = widest;
    }
    if (reasons.isEmpty() || placed == stop) {
      return new Placed(stop, null);
    }
    return new Placed(
        placed,
        "Stop moved from %s to %s, %s points past %s, so a quick wick is less likely to take it"
            .formatted(fmt(stop), fmt(placed), fmt(buffer), String.join(" and ", reasons)));
  }

  /**
   * The buffer: the larger of a share of the average wick against the trade and a share of the
   * average range.
   *
   * @param direction the trade's side
   * @param atr average candle range
   * @param recent recent candles
   * @param settings shares
   * @return price points
   */
  static double buffer(
      Direction direction, double atr, List<Candle> recent, StopGuardSettings settings) {
    double wicks = 0;
    for (Candle c : recent) {
      double open = c.open().doubleValue();
      double close = c.close().doubleValue();
      wicks +=
          direction.sign() > 0
              ? Math.min(open, close) - c.low().doubleValue()
              : c.high().doubleValue() - Math.max(open, close);
    }
    double averageWick = recent.isEmpty() ? 0 : wicks / recent.size();
    return Math.max(settings.wickShare() * averageWick, settings.minBufferAtr() * atr);
  }

  /** Of two stops, the one further from the entry. */
  private static double further(double a, double b, int sign) {
    return (a - b) * sign > 0 ? b : a;
  }

  /** A price for messages, without needless decimals. */
  private static String fmt(double v) {
    return v == Math.rint(v) && Math.abs(v) < 1e12
        ? Long.toString((long) v)
        : String.format(Locale.ROOT, "%.2f", v);
  }
}
