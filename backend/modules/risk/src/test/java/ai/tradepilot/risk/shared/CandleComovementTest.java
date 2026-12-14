package ai.tradepilot.risk.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The hourly-return correlation behind the shared risk cap (ADR-0061). */
class CandleComovementTest {

  private static final Instant START = Instant.parse("2026-12-10T00:00:00Z");

  @Test
  void marketsMovingTogetherCorrelateNearOne() {
    double[] moves = {1, -2, 3, 1, -1, 2, -3, 1, 2, -1, 1, -2, 3, 1, -1};
    assertThat(
            CandleComovement.correlation(
                    series("XAUTUSD", 3600, moves, 1), series("BTCUSD", 96000, moves, 20))
                .getAsDouble())
        .isCloseTo(1.0, within(0.01));
  }

  @Test
  void marketsMovingOppositeCorrelateNearMinusOne() {
    double[] moves = {1, -2, 3, 1, -1, 2, -3, 1, 2, -1, 1, -2, 3, 1, -1};
    assertThat(
            CandleComovement.correlation(
                    series("XAUTUSD", 3600, moves, 1), series("BTCUSD", 96000, moves, -20))
                .getAsDouble())
        .isCloseTo(-1.0, within(0.01));
  }

  @Test
  void tooFewCommonHoursGiveNoAnswer() {
    double[] moves = {1, -2, 3};
    assertThat(
            CandleComovement.correlation(
                series("XAUTUSD", 3600, moves, 1), series("BTCUSD", 96000, moves, 20)))
        .isEmpty();
  }

  /** Hourly candles whose closes follow the moves times a scale. */
  private static List<Candle> series(String symbol, double start, double[] moves, double scale) {
    List<Candle> out = new ArrayList<>();
    double price = start;
    for (int i = 0; i <= moves.length; i++) {
      if (i > 0) {
        price += moves[i - 1] * scale;
      }
      BigDecimal p = BigDecimal.valueOf(price);
      out.add(
          new Candle(
              symbol, Timeframe.H1, START.plusSeconds(3600L * i), p, p, p, p, BigDecimal.ONE));
    }
    return out;
  }
}
