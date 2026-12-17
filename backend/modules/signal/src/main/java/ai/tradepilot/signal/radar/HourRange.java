package ai.tradepilot.signal.radar;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.TreeMap;

/** Latest completed five minutes versus the twelve immediately preceding bars. */
public record HourRange(
    Instant closedAt, String high, String low, String close, String state, String rangeMultiple) {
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
