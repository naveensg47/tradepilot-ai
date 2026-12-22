package ai.tradepilot.signal.stops;

import ai.tradepilot.common.domain.Timeframe;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How much room a stop leaves for a normal pullback (ADR-0118), bound from {@code
 * tradepilot.signal.pullback-room.*}.
 *
 * @param timeframe the candle size a normal pullback is measured on
 * @param atrMultiple the stop is at least this many average ranges of that size away; 0 is off
 */
@ConfigurationProperties("tradepilot.signal.pullback-room")
public record PullbackSettings(
    @DefaultValue("15m") String timeframe, @DefaultValue("1.25") double atrMultiple) {

  /** Validates the values. */
  public PullbackSettings {
    Timeframe.fromCode(timeframe);
    if (!(atrMultiple >= 0)) {
      throw new IllegalArgumentException("pullback-room.atr-multiple must not be negative");
    }
  }

  /**
   * The candle size as a {@link Timeframe}.
   *
   * @return the timeframe
   */
  public Timeframe candleSize() {
    return Timeframe.fromCode(timeframe);
  }
}
