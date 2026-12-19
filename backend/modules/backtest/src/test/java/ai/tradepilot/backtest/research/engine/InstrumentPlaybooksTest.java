package ai.tradepilot.backtest.research.engine;

import static ai.tradepilot.analysis.setup.TestBars.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InstrumentPlaybooksTest {
  @Test
  void goldRequiresRoomForQueueAndRejectsBothEdges() {
    var bars = of(bar(101, 103, 99, 102), bar(112, 115, 111, 112), bar(105, 115, 99, 101));
    assertThat(InstrumentPlaybooks.rangeRoom(bars, 0, 1, 114, 100, 103, 11)).isTrue();
    assertThat(InstrumentPlaybooks.rangeRoom(bars, 0, 1, 114, 100, 103.01, 11)).isFalse();
    assertThat(InstrumentPlaybooks.rangeRoom(bars, 1, -1, 114, 100, 111, 11)).isTrue();
    assertThat(InstrumentPlaybooks.rangeRoom(bars, 2, 1, 114, 100, 101, 11)).isFalse();
  }

  @Test
  void bitcoinUsesOnlyTrailingRangeAndPriorVolatility() {
    var bars =
        of(
            flat(100),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            flat(102),
            bar(296, 300, 292, 298),
            bar(298, 300, 292, 294),
            flat(10000));
    assertThat(InstrumentPlaybooks.momentum(bars, 11, 1, 4, 200)).isTrue();
    assertThat(InstrumentPlaybooks.momentum(bars, 11, 1, 3.99, 200)).isFalse();
    assertThat(InstrumentPlaybooks.momentum(bars, 11, 1, 4, 201)).isFalse();
    assertThat(InstrumentPlaybooks.momentum(bars, 11, -1, 4, 200)).isFalse();
    assertThat(InstrumentPlaybooks.momentum(bars, 12, -1, 4, 198)).isTrue();
    assertThat(InstrumentPlaybooks.momentum(bars, 12, -1, 4, 200)).isFalse();
    assertThat(InstrumentPlaybooks.momentum(bars, 12, -1, Double.NaN, 198)).isFalse();
  }

  @Test
  void makerAndTakerFeesBothCount() {
    var c = new CostModel(.01, .01, 0, 0);
    assertThat(InstrumentPlaybooks.pays(100, 1, 2, c)).isFalse();
    assertThat(InstrumentPlaybooks.pays(100, -1, 2, c)).isTrue();
    assertThat(InstrumentPlaybooks.pays(100, -1, 2, c.stressed(1.5))).isFalse();
  }
}
