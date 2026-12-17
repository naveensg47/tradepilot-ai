package ai.tradepilot.signal.baseline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests {@link BaselineReplay}: both sides, stop first, default reward, invalid setups (R16). */
class BaselineReplayTest {

  private static final Instant T = Instant.parse("2026-12-17T09:00:00Z");

  /** A 5m candle {@code i} bars after T. */
  private static Candle bar(int i, double high, double low, double close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M5,
        T.plusSeconds(300L * i),
        BigDecimal.valueOf(close),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  @Test
  void longReachesItsTarget() {
    BaselineReplay.Result r =
        BaselineReplay.replay(
            Direction.LONG, 100, 95, 110, List.of(bar(0, 104, 99, 103), bar(1, 111, 102, 110)));
    assertThat(r.outcome()).isEqualTo(BaselineOutcome.WIN);
    assertThat(r.r()).isCloseTo(2.0, within(1e-9));
  }

  @Test
  void shortHitsItsStop() {
    BaselineReplay.Result r =
        BaselineReplay.replay(Direction.SHORT, 100, 104, 90, List.of(bar(0, 105, 99, 104)));
    assertThat(r.outcome()).isEqualTo(BaselineOutcome.LOSS);
    assertThat(r.r()).isEqualTo(-1);
  }

  @Test
  void aCandleTouchingBothCountsTheStop() {
    BaselineReplay.Result r =
        BaselineReplay.replay(Direction.LONG, 100, 95, 110, List.of(bar(0, 112, 94, 100)));
    assertThat(r.outcome()).isEqualTo(BaselineOutcome.LOSS);
  }

  @Test
  void clearPathUsesTwoR() {
    BaselineReplay.Result r =
        BaselineReplay.replay(Direction.SHORT, 100, 105, 0, List.of(bar(0, 101, 89, 90)));
    assertThat(r.outcome()).isEqualTo(BaselineOutcome.WIN);
    assertThat(r.r()).isCloseTo(BaselineReplay.DEFAULT_REWARD_R, within(1e-9));
  }

  @Test
  void neitherHitIsScoredAtTheLastClose() {
    BaselineReplay.Result r =
        BaselineReplay.replay(
            Direction.LONG, 100, 96, 120, List.of(bar(0, 103, 98, 101), bar(1, 104, 99, 102)));
    assertThat(r.outcome()).isEqualTo(BaselineOutcome.TIMED_OUT);
    assertThat(r.r()).isCloseTo(0.5, within(1e-9));
  }

  @Test
  void wrongSideStopOrTargetIsInvalidAndNoCandlesIsNoData() {
    assertThat(BaselineReplay.replay(Direction.LONG, 100, 101, 110, List.of()).outcome())
        .isEqualTo(BaselineOutcome.INVALID);
    assertThat(BaselineReplay.replay(Direction.SHORT, 100, 105, 101, List.of()).outcome())
        .isEqualTo(BaselineOutcome.INVALID);
    assertThat(BaselineReplay.replay(Direction.LONG, 100, 95, 110, List.of()).outcome())
        .isEqualTo(BaselineOutcome.NO_DATA);
  }
}
