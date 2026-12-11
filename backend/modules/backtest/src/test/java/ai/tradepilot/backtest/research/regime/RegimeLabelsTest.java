package ai.tradepilot.backtest.research.regime;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.strategy.PlaybookRegime;
import org.junit.jupiter.api.Test;

/** Encoding of regime labels and masking of signals by market kind. */
class RegimeLabelsTest {

  private static final byte UP = RegimeLabels.code(MarketRegime.TRENDING_UP);
  private static final byte DOWN = RegimeLabels.code(MarketRegime.TRENDING_DOWN);
  private static final byte RANGE = RegimeLabels.code(MarketRegime.RANGING);
  private static final byte CHAOS = RegimeLabels.code(MarketRegime.CHAOTIC);

  @Test
  void codesRoundTripAndMapToPlaybookSlots() {
    for (MarketRegime r : MarketRegime.values()) {
      assertThat(RegimeLabels.regime(RegimeLabels.code(r))).isEqualTo(r);
    }
    assertThat(RegimeLabels.regime(RegimeLabels.UNKNOWN)).isNull();
    assertThat(RegimeLabels.slot(UP)).isEqualTo(PlaybookRegime.TRENDING);
    assertThat(RegimeLabels.slot(DOWN)).isEqualTo(PlaybookRegime.TRENDING);
    assertThat(RegimeLabels.slot(RANGE)).isEqualTo(PlaybookRegime.RANGING);
    assertThat(RegimeLabels.slot(CHAOS)).isNull();
  }

  @Test
  void keepsOnlySignalsInTheChosenMarketWithTheirTag() {
    byte[] signals = {1, -1, 1, -1, 1};
    byte[] labels = {UP, DOWN, RANGE, CHAOS, RegimeLabels.UNKNOWN};

    assertThat(RegimeLabels.mask(signals, labels, PlaybookRegime.TRENDING, false, (byte) 2))
        .containsExactly(2, -2, 0, 0, 0);
    assertThat(RegimeLabels.mask(signals, labels, PlaybookRegime.RANGING, false, (byte) 1))
        .containsExactly(0, 0, 1, 0, 0);
  }

  @Test
  void withTheTrendOnlyDropsSignalsAgainstTheTrend() {
    byte[] signals = {1, -1, -1, 1};
    byte[] labels = {UP, UP, DOWN, DOWN};

    assertThat(RegimeLabels.mask(signals, labels, PlaybookRegime.TRENDING, true, (byte) 1))
        .containsExactly(1, 0, -1, 0);
  }
}
