package ai.tradepilot.execution.autopilot;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link TradingCosts}: the points a trade pays beyond its stop (ADR-0113). */
class TradingCostsTest {

  private final TradingCosts costs =
      new TradingCosts(
          new BigDecimal("18"),
          Map.of(
              "BTCUSD",
              new TradingCosts.SymbolCost(new BigDecimal("0.05"), new BigDecimal("10")),
              "XAUTUSD",
              new TradingCosts.SymbolCost(new BigDecimal("0.01"), new BigDecimal("0.3"))));

  @Test
  void roundTripFeesWithTaxInPoints() {
    // 45,600 x 0.05% x 2 x 1.18 = 53.81 points: trade 45 on 2026-12-21 paid about 48.
    assertThat(costs.feePoints("BTCUSD", new BigDecimal("45600"))).isEqualByComparingTo("53.808");
    // 3,640 x 0.01% x 2 x 1.18 = 0.86 points: gold trades paid 0.7 to 0.8.
    assertThat(costs.feePoints("XAUTUSD", new BigDecimal("3640"))).isEqualByComparingTo("0.85904");
  }

  @Test
  void aLossAlsoPaysTheUsualStopSlippage() {
    assertThat(costs.lossCostPoints("XAUTUSD", new BigDecimal("3640")))
        .isEqualByComparingTo("1.15904");
  }

  @Test
  void anInstrumentWithoutRatesCostsNothing() {
    assertThat(costs.lossCostPoints("ETHUSD", new BigDecimal("3000"))).isZero();
    assertThat(TradingCosts.none().feePoints("BTCUSD", new BigDecimal("45600"))).isZero();
  }
}
