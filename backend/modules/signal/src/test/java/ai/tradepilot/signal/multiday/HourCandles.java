package ai.tradepilot.signal.multiday;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Made-up 1 hour candles for the tests of this package. */
final class HourCandles {

  static final String SYMBOL = "BTCUSD";
  static final Instant START = Instant.parse("2026-11-01T00:00:00Z");

  /** The tested rule with its default numbers, on one instrument. */
  static final MultiDaySettings SETTINGS =
      new MultiDaySettings(true, List.of(SYMBOL), 0, 0, 0, 0, null, null, null, 24);

  private HourCandles() {}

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

  /**
   * A changeable list of quiet candles between 95 and 105, closing at 100, one short of what the
   * rule needs.
   */
  static List<Candle> quiet() {
    List<Candle> candles = new ArrayList<>();
    for (int hour = 0; hour < SETTINGS.candlesNeeded() - 1; hour++) {
      candles.add(candle(hour, 100, 105, 95, 100));
    }
    return candles;
  }
}
