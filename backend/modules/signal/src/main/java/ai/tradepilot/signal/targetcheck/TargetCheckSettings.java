package ai.tradepilot.signal.targetcheck;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Target check settings, bound from {@code tradepilot.signal.target-check.*} (ADR-0025).
 *
 * @param points the trader's default target in price points per instrument, for example {@code
 *     BTCUSD: 200}; the API caller can ask for another number
 * @param days how far back the check looks
 * @param maxHoldBars a replayed setup that reaches neither target nor stop within this many candles
 *     of its own size counts as "ran out of time" (same as the signal tracker's time stop)
 */
@ConfigurationProperties("tradepilot.signal.target-check")
public record TargetCheckSettings(
    Map<String, BigDecimal> points,
    @DefaultValue("90") int days,
    @DefaultValue("24") int maxHoldBars) {

  /** Copies the map and validates the numbers. */
  public TargetCheckSettings {
    points = points == null ? Map.of() : Map.copyOf(points);
    if (days < 1 || days > 365 || maxHoldBars < 1) {
      throw new IllegalArgumentException("target-check needs days 1-365 and maxHoldBars >= 1");
    }
  }
}
