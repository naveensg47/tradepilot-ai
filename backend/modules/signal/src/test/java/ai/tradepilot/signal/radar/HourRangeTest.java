package ai.tradepilot.signal.radar;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class HourRangeTest {
  private static final Instant END = Instant.EPOCH;

  private Candle bar(int i, int high, int low, int close) {
    return new Candle(
        "BTCUSD",
        Timeframe.M5,
        END.minusSeconds(i * 300L),
        BigDecimal.TEN,
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  private ArrayList<Candle> history() {
    var bars = new ArrayList<Candle>();
    for (int i = 13; i >= 2; i--) bars.add(bar(i, 11, 9, 10));
    return bars;
  }

  private HourRange replay(Candle test) {
    var bars = history();
    bars.add(test);
    bars.add(bar(0, 100, 1, 99));
    return HourRange.measure("BTCUSD", bars, END.plusSeconds(29));
  }

  @Test
  void separatesCloseFromWickWithoutFutureBars() {
    var up = replay(bar(1, 13, 9, 12));
    assertThat(up.state()).isEqualTo("ABOVE_RANGE");
    assertThat(up.rangeMultiple()).isEqualTo("2.00");
    assertThat(replay(bar(1, 11, 7, 8)).state()).isEqualTo("BELOW_RANGE");
    assertThat(replay(bar(1, 12, 9, 11)).state()).isEqualTo("FAILED_BREAK_HIGH");
    assertThat(replay(bar(1, 11, 8, 9)).state()).isEqualTo("FAILED_BREAK_LOW");
    assertThat(replay(bar(1, 12, 8, 9)).state()).isEqualTo("BOTH_SWEPT");
    assertThat(replay(bar(1, 11, 9, 10)).state()).isEqualTo("INSIDE");
  }

  @Test
  void refusesIncompleteOrAmbiguousHistory() {
    var bars = history();
    assertThat(HourRange.measure("BTCUSD", bars, END)).isNull();
    bars.add(bar(1, 12, 9, 11));
    bars.add(bars.get(1));
    assertThat(HourRange.measure("BTCUSD", bars, END)).isNull();
    bars.removeLast();
    bars.remove(2);
    assertThat(HourRange.measure("BTCUSD", bars, END)).isNull();
  }
}
