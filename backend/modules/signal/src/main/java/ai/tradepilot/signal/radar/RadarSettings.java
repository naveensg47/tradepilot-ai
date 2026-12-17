package ai.tradepilot.signal.radar;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Market radar settings, bound from {@code tradepilot.radar.*} (ADR-0086).
 *
 * @param enabled whether the radar reads anything; off returns empty readings
 * @param symbols instruments the radar reads
 * @param history how far back the 1m candles are loaded; 3m bars are built from them, so this sets
 *     how many 3m bars the reader gets (four hours gives 80)
 * @param fiveMinuteHistory how far back the 5m candles are loaded
 * @param cacheFor how long one reading is served before it is worked out again
 */
@ConfigurationProperties("tradepilot.radar")
public record RadarSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> symbols,
    @DefaultValue("4h") Duration history,
    @DefaultValue("10h") Duration fiveMinuteHistory,
    @DefaultValue("30s") Duration cacheFor) {

  /** Copies the list and checks the windows. */
  public RadarSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    if (history.isNegative() || history.isZero()) {
      throw new IllegalArgumentException("tradepilot.radar.history must be positive");
    }
    if (fiveMinuteHistory.isNegative() || fiveMinuteHistory.isZero()) {
      throw new IllegalArgumentException("tradepilot.radar.five-minute-history must be positive");
    }
    if (cacheFor.isNegative()) {
      throw new IllegalArgumentException("tradepilot.radar.cache-for must not be negative");
    }
  }
}
