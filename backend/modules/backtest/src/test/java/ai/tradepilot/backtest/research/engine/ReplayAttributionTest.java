package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ReplayAttributionTest {
  private final CostModel costs = new CostModel(.001, .002, .1, .2, .6, .05, .1, FundingRates.NONE);

  @Test
  void targetUsesOneMarketFillAndTaxedMakerFee() {
    double fees = 100 * .0022 + 110 * .0011;
    var t =
        new SimulatedTrade(
            1, 0, 300, 100, 110, (10 - fees) / 5, SimulatedTrade.Exit.TARGET, (fees + .5) / 5);
    var a = ReplayAttribution.of(t, 5, costs);
    assertThat(a.fees()).isCloseTo(fees / 5, within(1e-10));
    assertThat(a.gross()).isCloseTo(2.1, within(1e-10));
    assertThat(a.spread()).isEqualTo(.06);
    assertThat(a.slip()).isEqualTo(.04);
    assertThat(a.stopExtra()).isZero();
  }

  @Test
  void shortStopSeparatesAdditionalSlippage() {
    double fees = 207 * .0022;
    var t =
        new SimulatedTrade(
            -1, 0, 300, 100, 107, (-7 - fees) / 5, SimulatedTrade.Exit.STOP, (fees + 2) / 5);
    var a = ReplayAttribution.of(t, 5, costs);
    assertThat(a.stopExtra()).isCloseTo(.2, within(1e-10));
    assertThat(a.gross()).isCloseTo(-1, within(1e-10));
  }

  @Test
  void rejectsUnexplainedCostOrWrongNetAndCensoredTrades() {
    for (var reason :
        java.util.List.of(SimulatedTrade.Exit.TIME, SimulatedTrade.Exit.END_OF_DATA)) {
      var t = new SimulatedTrade(1, 0, 300, 100, 100, -.44 / 5, reason, 2.44 / 5);
      assertThatThrownBy(() -> ReplayAttribution.of(t, 5, costs))
          .isInstanceOf(IllegalArgumentException.class);
    }
    var bad = new SimulatedTrade(1, 0, 300, 100, 100, 0, SimulatedTrade.Exit.TIME, 1.44 / 5);
    assertThatThrownBy(() -> ReplayAttribution.of(bad, 5, costs))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void observedFundingCanCreditAShort() {
    var credits = new FundingRates(new long[] {300}, new double[] {.001}, 0, 300);
    var model = new CostModel(0, 0, 0, 0, 0, 0, 0, credits);
    var t = new SimulatedTrade(-1, 0, 300, 100, 100, .02, SimulatedTrade.Exit.TIME, -.02);
    var a = ReplayAttribution.of(t, 5, model);
    assertThat(a.funding()).isCloseTo(-.02, within(1e-10));
    assertThat(a.gross()).isCloseTo(0, within(1e-10));
  }
}
