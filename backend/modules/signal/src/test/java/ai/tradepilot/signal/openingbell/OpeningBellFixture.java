package ai.tradepilot.signal.openingbell;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Candles around the London open of Wednesday 16 Dec 2026 (08:00 London = 08:00 UTC). */
final class OpeningBellFixture {

  static final Instant LONDON_OPEN = Instant.parse("2026-12-16T08:00:00Z");

  private OpeningBellFixture() {}

  /** A 5 minute gold candle opening n candles after the London open. */
  static Candle m5(int n, String open, String high, String low, String close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M5,
        LONDON_OPEN.plus(Duration.ofMinutes(5L * n)),
        new BigDecimal(open),
        new BigDecimal(high),
        new BigDecimal(low),
        new BigDecimal(close),
        BigDecimal.TEN);
  }

  /** The opening range: high 2660, low 2650 (10 points). */
  static List<Candle> range() {
    return List.of(
        m5(0, "2655", "2660", "2652", "2657"),
        m5(1, "2657", "2659", "2650", "2653"),
        m5(2, "2653", "2658", "2651", "2656"));
  }
}
