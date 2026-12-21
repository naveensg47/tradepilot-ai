package ai.tradepilot.signal.radar;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.TreeMap;

/**
 * The latest closed five-minute candle against the hour before it (the twelve preceding bars), for
 * the radar card. Information only.
 *
 * @param closedAt when the latest candle closed
 * @param high highest price of the preceding hour
 * @param low lowest price of the preceding hour
 * @param close the latest candle's close
 * @param state INSIDE, ABOVE_RANGE, BELOW_RANGE, FAILED_BREAK_HIGH, FAILED_BREAK_LOW or BOTH_SWEPT
 * @param rangeMultiple the latest candle's range divided by the hour's average candle range
 */
public record HourRange(
    Instant closedAt, String high, String low, String close, String state, String rangeMultiple) {
  /**
   * Measures the latest closed candle, or returns null when any of the thirteen candles is missing,
   * duplicated, misaligned or from another instrument, or the hour has no range.
   *
   * @param symbol instrument
   * @param bars five-minute candles, forming ones included (they are ignored)
   * @param now the current time
   * @return the measurement, or null
   */
  static HourRange measure(String symbol, List<Candle> bars, Instant now) {
    Instant end = Timeframe.M5.floor(now);
    Instant start = end.minusSeconds(13 * 300);
    var window = new TreeMap<Instant, Candle>();
    for (Candle b : bars) {
      Instant at = b.openTime();
      if (at.isBefore(start) || !at.isBefore(end)) continue;
      if (!symbol.equals(b.symbol())
          || b.timeframe() != Timeframe.M5
          || !Timeframe.M5.floor(at).equals(at)
          || window.put(at, b) != null) return null;
    }
    if (window.size() != 13) return null;
    Candle last = window.pollLastEntry().getValue();
    BigDecimal high = window.firstEntry().getValue().high(),
        low = window.firstEntry().getValue().low(),
        sum = BigDecimal.ZERO;
    for (Candle b : window.values()) {
      high = high.max(b.high());
      low = low.min(b.low());
      sum = sum.add(b.high().subtract(b.low()));
    }
    if (high.compareTo(low) == 0) return null;
    boolean up = last.high().compareTo(high) > 0, down = last.low().compareTo(low) < 0;
    String state;
    if (up && down) state = "BOTH_SWEPT";
    else if (last.close().compareTo(high) > 0) state = "ABOVE_RANGE";
    else if (last.close().compareTo(low) < 0) state = "BELOW_RANGE";
    else if (up) state = "FAILED_BREAK_HIGH";
    else if (down) state = "FAILED_BREAK_LOW";
    else state = "INSIDE";
    BigDecimal span = last.high().subtract(last.low());
    return new HourRange(
        end,
        high.toPlainString(),
        low.toPlainString(),
        last.close().toPlainString(),
        state,
        sum.signum() == 0
            ? null
            : span.multiply(BigDecimal.valueOf(12))
                .divide(sum, 2, RoundingMode.HALF_UP)
                .toPlainString());
  }
}
