package ai.tradepilot.notification.chart;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the chart picture sent with "trade opened" and "trade closed" alerts (ADR-0065),
 * bound from {@code tradepilot.alerts.chart.*}.
 *
 * @param enabled {@code false} sends text only, as before
 * @param barsBefore candles shown before the entry
 * @param maxBars most candles in one picture; a longer trade uses bigger candles
 * @param width picture width in pixels
 * @param height picture height in pixels
 */
@ConfigurationProperties("tradepilot.alerts.chart")
public record ChartSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("48") int barsBefore,
    @DefaultValue("160") int maxBars,
    @DefaultValue("1200") int width,
    @DefaultValue("675") int height) {

  /** Keeps the numbers in a range Telegram and a phone screen handle well. */
  public ChartSettings {
    barsBefore = Math.clamp(barsBefore, 10, 200);
    maxBars = Math.clamp(maxBars, barsBefore + 10, 400);
    width = Math.clamp(width, 600, 2000);
    height = Math.clamp(height, 340, 1400);
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in application.yml
   */
  public static ChartSettings defaults() {
    return new ChartSettings(true, 48, 160, 1200, 675);
  }

  /**
   * The span the candles before the entry cover, at a candle size.
   *
   * @param candle the candle size
   * @return the span
   */
  public Duration before(Duration candle) {
    return candle.multipliedBy(barsBefore);
  }
}
