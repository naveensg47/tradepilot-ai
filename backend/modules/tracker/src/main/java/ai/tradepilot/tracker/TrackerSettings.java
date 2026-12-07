package ai.tradepilot.tracker;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.tracker}.
 *
 * @param entryWindowBars candles after the signal's candle closes during which the price may reach
 *     the entry; after that the signal expires. 1 means "until the next candle close", the same
 *     rule the autopilot uses for an unfilled entry
 * @param maxHoldBars candles after the signal's candle closes before an active paper trade is
 *     closed at the last price (time stop)
 */
@ConfigurationProperties("tradepilot.tracker")
public record TrackerSettings(int entryWindowBars, int maxHoldBars) {

  /** Validates the values and applies defaults (1 and 24) to zeros. */
  public TrackerSettings {
    entryWindowBars = entryWindowBars == 0 ? 1 : entryWindowBars;
    maxHoldBars = maxHoldBars == 0 ? 24 : maxHoldBars;
    if (entryWindowBars < 1 || maxHoldBars <= entryWindowBars) {
      throw new IllegalArgumentException(
          "tradepilot.tracker needs entry-window-bars >= 1 and max-hold-bars > entry-window-bars");
    }
  }

  /**
   * @return the default settings
   */
  public static TrackerSettings defaults() {
    return new TrackerSettings(1, 24);
  }
}
