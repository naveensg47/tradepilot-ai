package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EntryFeasibilityTest {
  @Test
  void requiresBothMargins() {
    assertThat(EntryFeasibility.selected(11, 10, 10, 1)).isTrue();
    assertThat(EntryFeasibility.selected(11, 10.1, 10, 1)).isFalse();
    assertThat(EntryFeasibility.selected(10, 1, 10, 1)).isFalse();
    assertThat(EntryFeasibility.selected(Double.NaN, 1, 10, 1)).isFalse();
  }

  @Test
  void symmetricPriceAndCostBoundaries() {
    var p = new ExitPlan(8, 10, 0, 12);
    for (int d : new int[] {-1, 1}) {
      double wick = 100 - 4 * d;
      assertThat(EntryFeasibility.viable(d, 100, wick, 100, p, 1)).isTrue();
      assertThat(EntryFeasibility.viable(d, 100, wick, 100 + d, p, 1)).isFalse();
      assertThat(EntryFeasibility.viable(d, 100, wick, wick, p, 1)).isFalse();
      assertThat(EntryFeasibility.viable(d, 100, 100 - 12 * d, 100 - 8 * d, p, 1)).isFalse();
      assertThat(EntryFeasibility.viable(d, 100, wick, 100 - d, p, 1.5)).isTrue();
    }
  }

  @Test
  void rejectsCherryPickingIfDroppedReturnsPositive() {
    var c = new EntryFeasibility.Cell();
    for (int i = 0; i < 30; i++) {
      c.add(true, 1);
      c.add(false, .1);
    }
    assertThat(c.passes()).isFalse();
    c.add(false, -5);
    assertThat(c.passes()).isTrue();
    assertThat(c.winners).isEqualTo(30);
    assertThat(c.losers).isOne();
  }
}
