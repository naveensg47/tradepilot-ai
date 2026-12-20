package ai.tradepilot.backtest.forward;

import ai.tradepilot.analysis.setup.Bars;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;

/** ADR 0101 features shared by replay and prospective observation. */
public final class MarketFeatures {
  private MarketFeatures() {}

  private static boolean during(Instant time, String zone, int start) {
    int minute = time.atZone(ZoneId.of(zone)).toLocalTime().toSecondOfDay() / 60;
    return minute >= start && minute < start + 120;
  }

  public static String session(Instant time) {
    if (during(time, "Europe/London", 480)) return "LONDON";
    if (during(time, "America/New_York", 570)) return "NEW_YORK";
    if (during(time, "Asia/Tokyo", 540)) return "TOKYO";
    return "OTHER";
  }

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
