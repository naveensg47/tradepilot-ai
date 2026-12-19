package ai.tradepilot.backtest.research.engine;

import static ai.tradepilot.analysis.setup.TestBars.bar;
import static ai.tradepilot.analysis.setup.TestBars.flat;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.setup.TestBars;
import org.junit.jupiter.api.Test;

class EntryLocationStudyTest {
  private byte result(int side, double close, double next) {
    var bars =
        TestBars.of(
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            flat(100),
            bar(100, 110, 90, close),
            flat(next));
    byte[] signals = new byte[13];
    signals[10] = signals[11] = (byte) side;
    var out = EntryLocationStudy.filter(bars, signals);
    assertThat(out[10]).isZero();
    assertThat(signals[11]).isEqualTo((byte) side);
    return out[11];
  }

  @Test
  void bothSidesIncludeMidpointAndIgnoreNextOpen() {
    for (int dir : new int[] {-1, 1}) {
      assertThat(result(dir, 100, 1000)).isEqualTo((byte) dir);
      assertThat(result(dir, 100 + dir, 1000)).isZero();
      assertThat(result(dir, 100 + dir, 1)).isZero();
      assertThat(result(dir, 100 - dir, 1)).isEqualTo((byte) dir);
    }
  }

  @Test
  void flatRangeCannotQualify() {
    var bars =
        TestBars.of(
            flat(100), flat(100), flat(100), flat(100), flat(100), flat(100), flat(100), flat(100),
            flat(100), flat(100), flat(100), flat(100));
    byte[] signals = new byte[12];
    signals[11] = 1;
    assertThat(EntryLocationStudy.filter(bars, signals)[11]).isZero();
  }
}
