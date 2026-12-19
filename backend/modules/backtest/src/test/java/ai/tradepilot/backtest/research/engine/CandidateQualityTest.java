package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.strategy.SetupFamily;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CandidateQualityTest {
  @Test
  void simultaneousSignalsBelongOnlyToActiveFamily() {
    byte up = RegimeLabels.code(MarketRegime.TRENDING_UP);
    byte range = RegimeLabels.code(MarketRegime.RANGING);
    byte[] labels = {up, up, up, up, range, range, range};
    byte[] raw = {1, 1, 1, -1, 1, 1, 1};
    assertThat(CandidateQuality.selected(SetupFamily.TREND_PULLBACK, raw, labels, 3))
        .containsExactly(0, 0, 1, 0, 0, 0, 0);
    assertThat(CandidateQuality.selected(SetupFamily.SWEEP_RECLAIM, raw, labels, 3))
        .containsExactly(0, 0, 0, 0, 0, 0, 1);
  }

  @Test
  void excludesUnavailableAndUnfinishedFromMeans() {
    var b = new CandidateQuality.Bucket();
    b.add(Optional.empty());
    b.add(Optional.of(new SimulatedTrade(1, 0, 300, 1, 1, 1, SimulatedTrade.Exit.END_OF_DATA, .1)));
    assertThat(b.csv()).isEqualTo("1,1,0,0,,,");
    b.add(Optional.of(new SimulatedTrade(1, 0, 300, 1, 1, -.25, SimulatedTrade.Exit.TIME, .3)));
    assertThat(b.csv()).isEqualTo("1,1,1,0,0.0500000,0.3000000,-0.2500000");
  }
}
