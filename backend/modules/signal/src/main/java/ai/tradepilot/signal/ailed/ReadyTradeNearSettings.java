package ai.tradepilot.signal.ailed;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * When the price counts as near a waiting trade, and how often that may be said (ADR-0152), bound
 * from {@code tradepilot.signal.ready-near.*}. Whether the message goes to the phone is the
 * trader's switch in Settings › Alerts.
 *
 * @param withinRanges near means at most this many average candle ranges from the trigger
 * @param quietFor after one heads-up, the same market stays quiet this long
 * @param maxPerDay most heads-ups per market in any 24 hours
 */
@ConfigurationProperties("tradepilot.signal.ready-near")
public record ReadyTradeNearSettings(
    @DefaultValue("1.0") double withinRanges,
    @DefaultValue("60m") Duration quietFor,
    @DefaultValue("6") int maxPerDay) {

  /** Validates the settings at startup. */
  public ReadyTradeNearSettings {
    if (!(withinRanges > 0) || withinRanges > 5) {
      throw new IllegalArgumentException("ready-near.within-ranges must be above 0, at most 5");
    }
    if (quietFor.isNegative()) {
      throw new IllegalArgumentException("ready-near.quiet-for must not be negative");
    }
    if (maxPerDay < 1) {
      throw new IllegalArgumentException("ready-near.max-per-day must be at least 1");
    }
  }
}
