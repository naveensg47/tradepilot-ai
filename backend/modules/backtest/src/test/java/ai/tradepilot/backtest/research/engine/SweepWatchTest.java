package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SweepWatchTest {
  @Test
  void inclusiveEdgesAreDirectional() {
    assertThat(SweepWatch.watch(90, 110, 92)).isEqualTo(1);
    assertThat(SweepWatch.watch(90, 110, 108)).isEqualTo(-1);
    assertThat(SweepWatch.watch(90, 110, 107.99)).isZero();
  }

  @Test
  void rejectsFlatMissingOrInconsistentWindows() {
    assertThat(SweepWatch.watch(100, 100, 100)).isZero();
    assertThat(SweepWatch.watch(Double.NaN, 110, 109)).isZero();
    assertThat(SweepWatch.watch(90, 110, 89)).isZero();
  }
}
