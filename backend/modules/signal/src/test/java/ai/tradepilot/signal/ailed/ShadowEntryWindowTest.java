package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ShadowEntryWindowTest {
  private final AiLedSettings settings = mock(AiLedSettings.class);
  private final StyleProfile style =
      new StyleProfile(
          "5m",
          3,
          new BigDecimal("1.2"),
          BigDecimal.ZERO,
          BigDecimal.ONE,
          BigDecimal.valueOf(3),
          Map.of("XAUTUSD", BigDecimal.TEN));

  private ArmedTrade trade(
      Direction direction, double armed, double stop, double target, double last) {
    return new ArmedTrade(
        1L,
        "XAUTUSD",
        1,
        new ReadyTrade(
            direction, SetupType.LIQUIDITY_SWEEP, 4, 100, stop, target, last, 0, 20, "test"),
        4,
        4,
        armed,
        Instant.EPOCH,
        Instant.EPOCH.plusSeconds(60));
  }

  private void configure() {
    when(settings.costOf("XAUTUSD")).thenReturn(BigDecimal.valueOf(3));
    when(settings.firstTargetFloorOf("XAUTUSD")).thenReturn(BigDecimal.valueOf(6));
    when(settings.minFirstTargetOf("XAUTUSD")).thenReturn(BigDecimal.valueOf(5));
  }

  private boolean accepts(ArmedTrade t, double mark, long seconds) {
    return ShadowEntryWindow.contains(
        t, settings, style, BigDecimal.valueOf(mark), Instant.EPOCH.plusSeconds(seconds));
  }

  @Test
  void fixedFloorAndExpiryApplyInBothDirections() {
    configure();
    for (Direction d : new Direction[] {Direction.LONG, Direction.SHORT}) {
      int s = d.sign();
      var t = trade(d, 100 - s * 2, 100 - s * 5, 100 + s * 7, 100 + s * 14);
      var w = ShadowEntryWindow.estimate(t, settings, style);
      assertThat(w.limit()).isEqualTo("FIRST_TARGET");
      assertThat(w.headroom()).isEqualTo("1");
      assertThat(accepts(t, 100 + s, 59)).isTrue();
      assertThat(accepts(t, 100 + s * 1.01, 59)).isFalse();
      assertThat(accepts(t, 100 - s, 30)).isFalse();
      assertThat(accepts(t, 100, 60)).isFalse();
    }
  }

  @Test
  void checksUnknownCostsAndStyleFallback() {
    var t = trade(Direction.LONG, 95, 95, 109, 115);
    assertThat(accepts(t, 100, 0)).isFalse();
    when(settings.costOf("XAUTUSD")).thenReturn(BigDecimal.valueOf(3));
    assertThat(ShadowEntryWindow.estimate(t, settings, style).headroom()).isNull();
    configure();
    assertThat(accepts(t, 100, 0)).isTrue();
  }

  @Test
  void pullbackUsesOriginalTriggerSenseAndStop() {
    configure();
    var t = trade(Direction.SHORT, 97, 105, 92, 85);
    assertThat(ShadowEntryWindow.estimate(t, settings, style).limit())
        .isEqualTo("PULLBACK_TRIGGER");
    assertThat(accepts(t, 99, 1)).isFalse();
    assertThat(accepts(t, 101, 1)).isTrue();
    assertThat(accepts(t, 105, 1)).isFalse();
  }

  @Test
  void finalRatioAndStopCanBindBeforeTheChaseGuard() {
    configure();
    var t = trade(Direction.LONG, 99, 90, 110, 113);
    assertThat(ShadowEntryWindow.estimate(t, settings, style).limit()).isEqualTo("FINAL_RATIO");
    assertThat(accepts(t, 100.45, 5)).isTrue();
    assertThat(accepts(t, 100.46, 5)).isFalse();
    var wide = trade(Direction.LONG, 99, 88, 110, 130);
    assertThat(ShadowEntryWindow.estimate(wide, settings, style).limit()).isEqualTo("STOP_WIDTH");
    assertThat(accepts(wide, 100.01, 5)).isFalse();
  }
}
