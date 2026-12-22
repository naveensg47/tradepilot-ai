package ai.tradepilot.execution.autopilot;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How far a stop must be from the entry compared with the trade's costs (ADR-0118), bound from
 * {@code tradepilot.trading.stop-floor.*}.
 *
 * @param costMultiple the stop is at least this many times the round-trip costs; 0 turns it off
 */
@ConfigurationProperties("tradepilot.trading.stop-floor")
public record StopFloorSettings(@DefaultValue("3") BigDecimal costMultiple) {

  /** Validates the multiple. */
  public StopFloorSettings {
    if (costMultiple == null || costMultiple.signum() < 0) {
      throw new IllegalArgumentException("stop-floor.cost-multiple must not be negative");
    }
  }
}
