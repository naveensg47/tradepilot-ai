package ai.tradepilot.execution.autopilot;

import ai.tradepilot.signal.decision.CostFloor;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * {@link CostFloor} from the real fee rates (ADR-0118): the stop is at least {@code cost-multiple}
 * times what a stopped-out trade pays in fees, tax and slippage. At 3 times, costs are at most a
 * third of the stop distance.
 */
@Component
public class CostStopFloor implements CostFloor {

  private final TradingCosts costs;
  private final StopFloorSettings settings;

  /**
   * Creates the floor.
   *
   * @param costs fee rates and usual slippage per instrument
   * @param settings the multiple
   */
  public CostStopFloor(TradingCosts costs, StopFloorSettings settings) {
    this.costs = costs;
    this.settings = settings;
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal minStopPoints(String symbol, BigDecimal entry) {
    return costs.lossCostPoints(symbol, entry).multiply(settings.costMultiple());
  }
}
