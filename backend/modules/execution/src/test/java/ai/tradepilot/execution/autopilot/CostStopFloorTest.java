package ai.tradepilot.execution.autopilot;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The closest stop from the real fee rates (ADR-0118). */
class CostStopFloorTest {

  private static final TradingCosts COSTS =
      new TradingCosts(
          new BigDecimal("18"),
          Map.of(
              "BTCUSD", new TradingCosts.SymbolCost(new BigDecimal("0.05"), BigDecimal.TEN),
              "XAUTUSD",
                  new TradingCosts.SymbolCost(new BigDecimal("0.01"), new BigDecimal("0.3"))));

  @Test
  void threeTimesTheRoundTripCosts() {
    CostStopFloor floor = new CostStopFloor(COSTS, new StopFloorSettings(new BigDecimal("3")));

    assertThat(floor.minStopPoints("BTCUSD", new BigDecimal("45000")))
        .isEqualByComparingTo("189.3");
    assertThat(floor.minStopPoints("XAUTUSD", new BigDecimal("3600")))
        .isEqualByComparingTo("3.4488");
  }

  @Test
  void zeroTurnsItOffAndAnUnknownInstrumentHasNoFloor() {
    assertThat(
            new CostStopFloor(COSTS, new StopFloorSettings(BigDecimal.ZERO))
                .minStopPoints("BTCUSD", new BigDecimal("45000")))
        .isEqualByComparingTo("0");
    assertThat(
            new CostStopFloor(COSTS, new StopFloorSettings(BigDecimal.TEN))
                .minStopPoints("ETHUSD", new BigDecimal("3000")))
        .isEqualByComparingTo("0");
  }
}
