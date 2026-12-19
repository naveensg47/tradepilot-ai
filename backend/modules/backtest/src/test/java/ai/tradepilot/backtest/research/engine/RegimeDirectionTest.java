package ai.tradepilot.backtest.research.engine;

import static ai.tradepilot.analysis.regime.MarketRegime.*;
import static ai.tradepilot.analysis.setup.TestBars.*;
import static ai.tradepilot.backtest.research.regime.RegimeLabels.code;
import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RegimeDirectionTest {
  @Test
  void requiresStableSameTrendAndStrictNextClose() {
    var bars = of(flat(10), flat(10), bar(10, 12, 9, 11), flat(12), flat(13), flat(14));
    byte up = code(TRENDING_UP), range = code(RANGING);
    byte[] labels = {up, up, up, up, up, range};
    assertThat(RegimeDirection.reclaim(bars, new byte[] {0, 1, 1, 0, 1, 0}, labels, 3))
        .containsExactly(0, 0, 0, 0, 0, 0);
    assertThat(RegimeDirection.reclaim(bars, new byte[] {0, 0, 0, 1, 0, 0}, labels, 3))
        .containsExactly(0, 0, 0, 0, 1, 0);
  }

  @Test
  void mirrorsShortAndPreservesStableRange() {
    var bars = of(flat(10), flat(10), flat(10), flat(9), flat(8), flat(8), flat(8));
    byte d = code(TRENDING_DOWN), r = code(RANGING);
    assertThat(
            RegimeDirection.reclaim(
                bars, new byte[] {0, 0, -1, -1, 1, 0, 1}, new byte[] {d, d, d, d, r, r, r}, 3))
        .containsExactly(0, 0, 0, -1, 0, 0, 1);
  }

  @Test
  void fixedHorizonStartsAtOpenAndAccountsForBothFills() {
    var bars = of(flat(100), flat(99), flat(98), flat(1000));
    var costs = new CostModel(0, .001, 0, 1);
    var x = RegimeDirection.endpoint(bars, 0, -1, 3, costs);
    assertThat(x.points()).isEqualTo(2);
    assertThat(x.net()).isCloseTo(-.198, within(1e-10));
    assertThat(RegimeDirection.endpoint(bars, 2, 1, 3, costs)).isNull();
    assertThat(RegimeDirection.endpoint(bars, 0, 1, 3, costs).points()).isEqualTo(-2);
  }
}
