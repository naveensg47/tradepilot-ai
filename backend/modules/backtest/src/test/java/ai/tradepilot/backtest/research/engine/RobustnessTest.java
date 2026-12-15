package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Bootstrap confidence and shuffled drawdown are steady and sensible. */
class RobustnessTest {

  @Test
  void onlyWinningTradesGiveFullConfidence() {
    Robustness.Edge edge = Robustness.edge(new double[] {1, 2, 0.5, 1});

    assertThat(edge.confidencePct()).isEqualTo(100);
    assertThat(edge.lowAvgR()).isPositive();
  }

  @Test
  void aCoinFlipEdgeIsNotConfident() {
    double[] r = new double[200];
    for (int i = 0; i < r.length; i++) {
      r[i] = i % 2 == 0 ? 1 : -1;
    }
    Robustness.Edge edge = Robustness.edge(r);

    assertThat(edge.confidencePct()).isBetween(20.0, 80.0);
    assertThat(edge.lowAvgR()).isNegative();
  }

  @Test
  void theSameTradesAlwaysGiveTheSameNumbers() {
    double[] r = {1.5, -1, -1, 2, -1, 0.3, -1, 1.5};

    assertThat(Robustness.edge(r)).isEqualTo(Robustness.edge(r));
    assertThat(Robustness.worstLikelyDrawdown(r)).isEqualTo(Robustness.worstLikelyDrawdown(r));
  }

  @Test
  void shuffledDrawdownIsAtLeastTheLongestRunOfLossesCanMake() {
    double[] r = {-1, -1, -1, 2, 2, 2};

    // Some order puts all three losses together after a peak; the 95th percentile sees it.
    assertThat(Robustness.worstLikelyDrawdown(r)).isCloseTo(3.0, within(1e-9));
    assertThat(Robustness.worstLikelyDrawdown(new double[0])).isZero();
  }
}
