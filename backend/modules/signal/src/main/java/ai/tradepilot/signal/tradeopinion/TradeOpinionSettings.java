package ai.tradepilot.signal.tradeopinion;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the opinions, bound from {@code tradepilot.trade-opinion.*} (ADR-0175).
 *
 * @param enabled {@code false} asks for no new opinions
 * @param within how long after its entry a trade can still get one; later it would describe another
 *     market than the one the trade was taken in
 * @param retryAfter wait before the AI is asked again when it could not answer
 */
@ConfigurationProperties("tradepilot.trade-opinion")
public record TradeOpinionSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("1h") Duration within,
    @DefaultValue("5m") Duration retryAfter) {

  /** Validates the settings at startup. */
  public TradeOpinionSettings {
    if (within.compareTo(Duration.ofMinutes(5)) < 0 || within.compareTo(Duration.ofHours(24)) > 0) {
      throw new IllegalArgumentException("trade-opinion.within must be 5m to 24h");
    }
    if (retryAfter.compareTo(Duration.ofMinutes(1)) < 0) {
      throw new IllegalArgumentException("trade-opinion.retry-after must be at least 1m");
    }
  }
}
