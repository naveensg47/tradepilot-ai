package ai.tradepilot.signal.secondlook;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the second look, bound from {@code tradepilot.signal.second-look.*} (ADR-0134).
 *
 * @param enabled {@code false} enters waiting trades on touch, as before
 * @param maxWait longest the entry waits for the look, gathering the facts included; then the trade
 *     is entered as planned
 * @param followFor how long a look is followed to its first target or stop
 */
@ConfigurationProperties("tradepilot.signal.second-look")
public record SecondLookSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("10s") Duration maxWait,
    @DefaultValue("24h") Duration followFor) {

  /** Validates the settings at startup. */
  public SecondLookSettings {
    if (maxWait.compareTo(Duration.ofSeconds(1)) < 0
        || maxWait.compareTo(Duration.ofSeconds(30)) > 0) {
      throw new IllegalArgumentException("second-look.max-wait must be 1s to 30s");
    }
    if (followFor.compareTo(Duration.ofHours(1)) < 0
        || followFor.compareTo(Duration.ofHours(48)) > 0) {
      throw new IllegalArgumentException("second-look.follow-for must be 1h to 48h");
    }
  }
}
