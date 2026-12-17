package ai.tradepilot.signal.afternews;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Gold candles around a US CPI release at 13:30 UTC on Wednesday 16 Dec 2026. */
final class AfterNewsFixture {

  static final Instant RELEASE = Instant.parse("2026-12-16T13:30:00Z");

  private AfterNewsFixture() {}

  /** A 5 minute gold candle opening n candles after the release (negative: before it). */
  static Candle m5(int n, String open, String high, String low, String close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M5,
        RELEASE.plus(Duration.ofMinutes(5L * n)),
        new BigDecimal(open),
        new BigDecimal(high),
        new BigDecimal(low),
        new BigDecimal(close),
        BigDecimal.TEN);
  }

  /** Twelve quiet candles before the news, each 2 points tall. */
  static List<Candle> before() {
    List<Candle> quiet = new ArrayList<>();
    for (int n = -12; n < 0; n++) {
      quiet.add(m5(n, "2651", "2652", "2650", "2651"));
    }
    return quiet;
  }

  /** The spike: up 13 points, from 2649 to 2662, closing at 2660. */
  static Candle spike() {
    return m5(0, "2650", "2662", "2649", "2660");
  }
}
