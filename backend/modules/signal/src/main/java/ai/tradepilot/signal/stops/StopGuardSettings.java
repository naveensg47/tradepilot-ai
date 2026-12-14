package ai.tradepilot.signal.stops;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for stop-hunt-proof stops (ADR-0060), under {@code tradepilot.signal.stop-guard}.
 *
 * @param enabled switch the guard on or off
 * @param lookback how many recent entry-chart candles to read for swings and wicks
 * @param wickShare the buffer is at least this share of the average wick against the trade
 * @param minBufferAtr the buffer is at least this many average candle ranges
 * @param maxShiftAtr the stop moves at most this many average candle ranges further away
 * @param roundSteps round-number spacing per instrument in price points (for example BTCUSD 500)
 */
@ConfigurationProperties("tradepilot.signal.stop-guard")
public record StopGuardSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("24") int lookback,
    @DefaultValue("0.5") double wickShare,
    @DefaultValue("0.1") double minBufferAtr,
    @DefaultValue("1.0") double maxShiftAtr,
    Map<String, BigDecimal> roundSteps) {

  /** Fills defaults and keeps the numbers sensible. */
  public StopGuardSettings {
    lookback = Math.max(3, lookback);
    wickShare = Math.max(0, wickShare);
    minBufferAtr = Math.max(0, minBufferAtr);
    maxShiftAtr = Math.max(0, maxShiftAtr);
    roundSteps = roundSteps == null ? Map.of() : Map.copyOf(roundSteps);
  }

  /**
   * The round-number spacing of one instrument.
   *
   * @param symbol instrument
   * @return price points, or 0 when none is set
   */
  public double roundStepOf(String symbol) {
    BigDecimal step = roundSteps.get(symbol);
    return step == null ? 0 : step.doubleValue();
  }
}
