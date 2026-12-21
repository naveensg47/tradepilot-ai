package ai.tradepilot.signal.reentry;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Decides whether a stopped trade deserves its one re-entry (ADR-0060). Pure, so every rule is
 * unit-tested. For a buy (a sell is the mirror image), with the candles from the stop-out on:
 *
 * <ol>
 *   <li>the lowest low since the stop-out (the wick) is at most {@code maxWickAtr} average ranges
 *       below the stop; deeper is a real break, not a hunt;
 *   <li>the last closed candle closed at least {@code minReclaimAtr} average ranges back above the
 *       stop;
 *   <li>Target 1 has not traded since, and is still above that close.
 * </ol>
 *
 * The re-entry keeps the original targets and puts its stop {@code stopBufferAtr} average ranges
 * below the wick. The usual price checks and the discipline layer still decide whether it trades.
 */
public final class ReEntryRule {

  private ReEntryRule() {}

  /**
   * The original trade's idea.
   *
   * @param direction side
   * @param setupType setup
   * @param conviction conviction 1-5
   * @param target1 first target
   * @param target2 second target, or 0
   * @param target3 final target, or 0
   * @param style the original's trade type (ADR-0114), kept by the re-entry; {@code null} when it
   *     had none
   */
  public record Original(
      Direction direction,
      SetupType setupType,
      int conviction,
      double target1,
      double target2,
      double target3,
      TradingStyle style) {

    /**
     * An original without a trade type.
     *
     * @param direction side
     * @param setupType setup
     * @param conviction conviction 1-5
     * @param target1 first target
     * @param target2 second target, or 0
     * @param target3 final target, or 0
     */
    public Original(
        Direction direction,
        SetupType setupType,
        int conviction,
        double target1,
        double target2,
        double target3) {
      this(direction, setupType, conviction, target1, target2, target3, null);
    }
  }

  /**
   * Checks one stop-out.
   *
   * @param out the stopped trade
   * @param original its targets and setup
   * @param since candles from the one holding the stop-out to the last closed one, oldest first
   * @param atr average candle range
   * @param settings limits
   * @return the re-entry idea, or empty
   */
  public static Optional<ReadyTrade> check(
      StopOut out, Original original, List<Candle> since, double atr, ReEntrySettings settings) {
    if (since.isEmpty() || atr <= 0 || original.direction() != out.direction()) {
      return Optional.empty();
    }
    int sign = out.direction().sign();
    double wick = Double.NaN;
    double best = Double.NaN;
    for (Candle c : since) {
      double against = sign > 0 ? c.low().doubleValue() : c.high().doubleValue();
      double toward = sign > 0 ? c.high().doubleValue() : c.low().doubleValue();
      wick = Double.isNaN(wick) || (wick - against) * sign > 0 ? against : wick;
      best = Double.isNaN(best) || (toward - best) * sign > 0 ? toward : best;
    }
    double close = since.get(since.size() - 1).close().doubleValue();
    double depth = (out.stop() - wick) * sign;
    if (depth > settings.maxWickAtr() * atr) {
      return Optional.empty();
    }
    if ((close - out.stop()) * sign < settings.minReclaimAtr() * atr) {
      return Optional.empty();
    }
    if ((original.target1() - best) * sign <= 0 || (original.target1() - close) * sign <= 0) {
      return Optional.empty();
    }
    double stop = wick - settings.stopBufferAtr() * atr * sign;
    return Optional.of(
        new ReadyTrade(
            out.direction(),
            original.setupType(),
            original.conviction(),
            close,
            stop,
            original.target1(),
            original.target2(),
            original.target3(),
            settings.validMinutes(),
            "Re-entry: a wick to %s took the stop at %s and the price closed back at %s."
                .formatted(fmt(wick), fmt(out.stop()), fmt(close)),
            original.style()));
  }

  /**
   * The average high-low range of some candles.
   *
   * @param candles candles
   * @return the average, or 0 for none
   */
  public static double averageRange(List<Candle> candles) {
    return candles.stream()
        .mapToDouble(c -> c.high().subtract(c.low()).doubleValue())
        .average()
        .orElse(0);
  }

  /** A price for messages, without needless decimals. */
  private static String fmt(double v) {
    return v == Math.rint(v) && Math.abs(v) < 1e12
        ? Long.toString((long) v)
        : String.format(Locale.ROOT, "%.2f", v);
  }
}
