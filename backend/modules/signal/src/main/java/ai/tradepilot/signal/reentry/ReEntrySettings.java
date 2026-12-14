package ai.tradepilot.signal.reentry;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the one re-entry after a wick stop-out (ADR-0060), under {@code
 * tradepilot.signal.re-entry}.
 *
 * @param enabled switch re-entries on or off
 * @param window how long after the stop-out the price may close back
 * @param maxWickAtr a wick deeper than this many average ranges past the stop is a real break
 * @param minReclaimAtr the close must be at least this many average ranges back past the stop
 * @param stopBufferAtr the new stop sits this many average ranges beyond the wick
 * @param validMinutes how long the re-entry idea stays valid once fired
 */
@ConfigurationProperties("tradepilot.signal.re-entry")
public record ReEntrySettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("30m") Duration window,
    @DefaultValue("1.0") double maxWickAtr,
    @DefaultValue("0.1") double minReclaimAtr,
    @DefaultValue("0.2") double stopBufferAtr,
    @DefaultValue("15") int validMinutes) {

  /** Keeps the numbers sensible. */
  public ReEntrySettings {
    window = window == null || window.isNegative() ? Duration.ofMinutes(30) : window;
    maxWickAtr = Math.max(0, maxWickAtr);
    minReclaimAtr = Math.max(0, minReclaimAtr);
    stopBufferAtr = Math.max(0, stopBufferAtr);
    validMinutes = Math.max(5, validMinutes);
  }
}
