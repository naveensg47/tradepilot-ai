package ai.tradepilot.backtest.dayreplay;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShadowRetestTest {
  private static final Instant T = Instant.parse("2026-12-14T01:00:00Z");

  private DayPlan plan(Direction d, String detail) {
    return new DayPlan(
        1,
        "BTCUSD",
        d,
        "BREAKOUT",
        4,
        100,
        100 - d.sign() * 5,
        100 + d.sign() * 12,
        0,
        0,
        2,
        "test",
        T,
        T.plusSeconds(180),
        "EXPIRED",
        T.plusSeconds(15),
        detail,
        false);
  }

  private DayPlan veto(Direction d) {
    return plan(
        d, "The price jumped to 105, a third of the way to TP1 past the trigger; not chasing");
  }

  private Candle bar(int minute, int low, int high, int close) {
    var p = BigDecimal.valueOf(close);
    return new Candle(
        "BTCUSD",
        Timeframe.M1,
        T.plusSeconds(60L * minute),
        p,
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        p,
        BigDecimal.ONE);
  }

  @Test
  void requiresAnActualVetoAndClosedPostVetoBar() {
    var bars = List.of(bar(0, 90, 120, 100), bar(1, 99, 107, 102));
    assertThat(ShadowRetest.inspect(plan(Direction.LONG, "expired"), bars, T.plusSeconds(180)))
        .isNull();
    assertThat(ShadowRetest.inspect(veto(Direction.LONG), bars, T.plusSeconds(119)).state())
        .isEqualTo("PENDING");
    assertThat(ShadowRetest.inspect(veto(Direction.LONG), bars, T.plusSeconds(120)))
        .isEqualTo(new ShadowRetest("RETEST", T.plusSeconds(120), 102.0));
    assertThat(
            ShadowRetest.inspect(
                    veto(Direction.SHORT), List.of(bar(1, 96, 101, 98)), T.plusSeconds(120))
                .state())
        .isEqualTo("RETEST");
  }

  @Test
  void refusesGapsAndDuplicateEvidence() {
    var b = bar(1, 99, 105, 100);
    for (var bars : List.of(List.of(bar(2, 99, 105, 100)), List.of(b, b))) {
      assertThat(ShadowRetest.inspect(veto(Direction.LONG), bars, T.plusSeconds(180)).state())
          .isEqualTo("DATA_GAP");
    }
  }

  @Test
  void doesNotChaseOrCountAnExpiredTouch() {
    var bars = List.of(bar(1, 99, 109, 107), bar(2, 99, 106, 101));
    assertThat(ShadowRetest.inspect(veto(Direction.LONG), bars, T.plusSeconds(180)).state())
        .isEqualTo("NO_CONFIRMED_RETEST");
  }

  @Test
  void invalidationAndUnknownPathsTakePriority() {
    assertThat(
            ShadowRetest.inspect(
                    veto(Direction.LONG), List.of(bar(1, 94, 108, 102)), T.plusSeconds(120))
                .state())
        .isEqualTo("STOP_SEEN");
    assertThat(
            ShadowRetest.inspect(
                    veto(Direction.SHORT), List.of(bar(1, 87, 106, 99)), T.plusSeconds(120))
                .state())
        .isEqualTo("AMBIGUOUS");
  }
}
