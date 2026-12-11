package ai.tradepilot.signal.ailed;

import ai.tradepilot.signal.decision.TargetFloor;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * The cost floor on first targets (ADR-0044): TP1 must be at least {@code tp1-cost-multiple} times
 * the instrument's round-trip costs ({@code tradepilot.signal.ai-led.cost-points}) from the entry.
 * With gold's 3 points of costs and the default multiple of 2, TP1 is at least 6 points, so a trade
 * that only reaches TP1 still keeps about 3 points after costs.
 */
@Component
public class CostAwareTargets implements TargetFloor {

  private final AiLedSettings settings;

  /**
   * @param settings the configured costs and multiple
   */
  public CostAwareTargets(AiLedSettings settings) {
    this.settings = settings;
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal firstTargetFloor(String symbol) {
    return settings.firstTargetFloorOf(symbol);
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal costPoints(String symbol) {
    return settings.costOf(symbol);
  }
}
