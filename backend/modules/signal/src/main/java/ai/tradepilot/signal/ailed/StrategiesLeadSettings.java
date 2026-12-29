package ai.tradepilot.signal.ailed;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of "strategies lead", bound from {@code tradepilot.signal.strategies-lead.*} (ADR-0144).
 *
 * @param enabled {@code true} lets the AI look for its own trades less often on a market where an
 *     adopted strategy is in use
 * @param slower how many times longer the gaps between the AI's own reads are there
 */
@ConfigurationProperties("tradepilot.signal.strategies-lead")
public record StrategiesLeadSettings(
    @DefaultValue("true") boolean enabled, @DefaultValue("4") int slower) {

  /** Checks the factor. */
  public StrategiesLeadSettings {
    if (slower < 1 || slower > 24) {
      throw new IllegalArgumentException("strategies-lead.slower must be between 1 and 24");
    }
  }
}
