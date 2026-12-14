package ai.tradepilot.signal.stops;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.decision.StopPlacement.Placed;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Stop-hunt-proof stops (ADR-0060) on gold: average range 10 points, so the buffer is at least 1
 * point; round numbers every 10 points.
 */
class StopGuardTest {

  private static final double ATR = 10;
  private static final StopGuardSettings SETTINGS =
      new StopGuardSettings(true, 24, 0.5, 0.1, 1.0, Map.of("XAUTUSD", new BigDecimal("10")));

  @Test
  void stopRightAtASwingLowMovesBelowIt() {
    // Candles with 4-point lower wicks: buffer 2 points. A swing low at 3653 sits 1 point from the
    // planned stop 3652, so the stop goes to 3651; that is within 2 points of the round number
    // 3650, so it moves past that too, to 3648.
    List<Candle> recent = List.of(candle(3660, 3664, 3656, 3662), candle(3662, 3666, 3653, 3657));

    Placed placed = StopGuard.place(Direction.LONG, 3661, 3652, ATR, recent, 10, SETTINGS);

    assertThat(placed.stop()).isEqualTo(3648.0);
    assertThat(placed.why()).contains("swing low at 3653").contains("round number 3650");
  }

  @Test
  void stopNearARoundNumberMovesPastItForASell() {
    // Upper wicks of 2 points: buffer 1 point. The stop 3700.5 sits on 3700, so it goes to 3701.
    List<Candle> recent = List.of(candle(3690, 3694, 3688, 3692));

    Placed placed = StopGuard.place(Direction.SHORT, 3690, 3699.5, ATR, recent, 10, SETTINGS);

    assertThat(placed.stop()).isEqualTo(3701.0);
  }

  @Test
  void stopClearOfEveryLevelStays() {
    List<Candle> recent = List.of(candle(3660, 3664, 3656, 3662));

    Placed placed = StopGuard.place(Direction.LONG, 3661, 3645, ATR, recent, 10, SETTINGS);

    assertThat(placed.moved()).isFalse();
    assertThat(placed.stop()).isEqualTo(3645.0);
  }

  @Test
  void stopNeverMovesMoreThanTheCap() {
    // Huge 40-point wicks make a 20-point buffer, but the cap is one average range (10 points).
    List<Candle> recent = List.of(candle(3660, 3664, 3612, 3662), candle(3662, 3666, 3652, 3664));

    Placed placed = StopGuard.place(Direction.LONG, 3661, 3652, ATR, recent, 0, SETTINGS);

    assertThat(placed.stop()).isEqualTo(3642.0);
  }

  @Test
  void stopOnTheWrongSideIsLeftAlone() {
    Placed placed =
        StopGuard.place(Direction.LONG, 3661, 3670, ATR, List.of(candle(1, 2, 1, 2)), 10, SETTINGS);

    assertThat(placed.moved()).isFalse();
  }

  /** A gold 5-minute candle. */
  static Candle candle(double open, double high, double low, double close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.fromCode("5m"),
        Instant.parse("2026-12-14T09:00:00Z"),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }
}
