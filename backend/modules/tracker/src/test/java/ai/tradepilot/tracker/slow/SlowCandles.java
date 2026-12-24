package ai.tradepilot.tracker.slow;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Made-up 1 hour candles for the tests of this package. */
final class SlowCandles {

  static final String SYMBOL = "BTCUSD";
  static final Instant START = Instant.parse("2026-11-01T00:00:00Z");

  /** The tested rule with its default numbers, on one instrument. */
  static final SlowTradeSettings SETTINGS =
      new SlowTradeSettings(true, List.of(SYMBOL), 0, 0, null, null, null, null, null);

  private SlowCandles() {}

  /** The candle {@code hour} hours after {@link #START}. */
  static Candle candle(int hour, double open, double high, double low, double close) {
    return new Candle(
        SYMBOL,
        Timeframe.H1,
        START.plus(Duration.ofHours(hour)),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  /** A changeable list of {@code count} quiet candles between 95 and 105. */
  static List<Candle> flat(int count) {
    List<Candle> candles = new ArrayList<>();
    for (int hour = 0; hour < count; hour++) {
      candles.add(candle(hour, 100, 105, 95, 100));
    }
    return candles;
  }
}
