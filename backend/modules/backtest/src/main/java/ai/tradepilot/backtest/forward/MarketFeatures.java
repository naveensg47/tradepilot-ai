package ai.tradepilot.backtest.forward;

import ai.tradepilot.analysis.setup.Bars;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;

/**
 * ADR 0101 market features shared by historical replay and the forward evidence ledger: which
 * trading session a time falls in, and how far price typically travels in an hour.
 */
public final class MarketFeatures {
  private MarketFeatures() {}

  /** Whether a time is within two hours of {@code start} minutes after local midnight in zone. */
  private static boolean during(Instant time, String zone, int start) {
    int minute = time.atZone(ZoneId.of(zone)).toLocalTime().toSecondOfDay() / 60;
    return minute >= start && minute < start + 120;
  }

  /**
   * The busy session a time opens into.
   *
   * @param time the moment
   * @return LONDON, NEW_YORK or TOKYO during each session's first two local hours, else OTHER
   */
  public static String session(Instant time) {
    if (during(time, "Europe/London", 480)) return "LONDON";
    if (during(time, "America/New_York", 570)) return "NEW_YORK";
    if (during(time, "Asia/Tokyo", 540)) return "TOKYO";
    return "OTHER";
  }

  /**
   * The median hourly excursion in one direction over the last 24 hours of five-minute bars.
   *
   * @param b the bars
   * @param end index after the last bar to use; needs 288 bars before it
   * @param d 1 for upward excursions, -1 for downward
   * @return the median best move from each hour's open, or NaN with too little history
   */
  public static double movement(Bars b, int end, int d) {
    if (end < 288) return Double.NaN;
    double[] moves = new double[24];
    for (int k = 0; k < 24; k++, end -= 12) {
      double start = b.open(end - 12);
      for (int i = end - 12; i < end; i++)
        moves[k] = Math.max(moves[k], d * ((d == 1 ? b.high(i) : b.low(i)) - start));
    }
    Arrays.sort(moves);
    return (moves[11] + moves[12]) / 2;
  }
}
