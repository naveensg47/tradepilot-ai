package ai.tradepilot.analysis.indicator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Indicator settings, bound from {@code tradepilot.analysis.indicators.*}. Periods follow the
 * common textbook defaults so results match what any charting tool shows.
 *
 * @param percentileWindow history used for the ATR and band-width percentiles (regime switch)
 * @param slopeBars bars over which the EMA 50 slope is measured
 * @param swingBars bars searched for the swing high and low used for stops and targets
 * @param minBars fewer stored candles than this and the analysis is skipped
 * @param pivotBars candles on each side a swing high or low needs to count as a pivot (structure
 *     points used for stops and the next barrier, ADR-0029)
 */
@ConfigurationProperties("tradepilot.analysis.indicators")
public record IndicatorSettings(
    @DefaultValue("90d") Duration percentileWindow,
    @DefaultValue("5") int slopeBars,
    @DefaultValue("50") int swingBars,
    @DefaultValue("300") int minBars,
    @DefaultValue("3") int pivotBars) {

  /** Validates the settings at startup. */
  public IndicatorSettings {
    if (slopeBars < 1 || swingBars < 2 || minBars < 210 || pivotBars < 1) {
      throw new IllegalArgumentException(
          "slopeBars >= 1, swingBars >= 2, pivotBars >= 1 and minBars >= 210 (EMA 200 needs"
              + " history)");
    }
  }

  /** Returns the default settings, for tests. */
  public static IndicatorSettings defaults() {
    return new IndicatorSettings(Duration.ofDays(90), 5, 50, 300, 3);
  }
}
