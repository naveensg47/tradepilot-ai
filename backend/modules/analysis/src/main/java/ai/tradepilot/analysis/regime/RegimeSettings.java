package ai.tradepilot.analysis.regime;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Regime classifier thresholds, bound from {@code tradepilot.analysis.regime.*}. Defaults follow
 * the HLD table "Market regime switch".
 *
 * @param adxTrend ADX at or above this, with a sloping EMA 50, is a trend
 * @param adxRange ADX below this, with narrow bands, is a range
 * @param minSlopePct the EMA 50 must move at least this many percent over the slope window to count
 *     as sloping
 * @param narrowBandPercentile band width at or below this percentile counts as narrow
 * @param chaoticAtrPercentile ATR% at or above this percentile of ~90 days is a volatility shock
 * @param chaoticExitPercentile once chaotic, ATR% must fall below this percentile to leave
 * @param shockRangeAtr a single candle range of this many ATRs is a shock
 * @param gapAtr an open this many ATRs away from the previous close is a gap
 * @param chaoticCooldownBars candles that stay chaotic after the last shock or gap
 * @param walkBars candles replayed through the rules so the label carries its history (hysteresis)
 */
@ConfigurationProperties("tradepilot.analysis.regime")
public record RegimeSettings(
    @DefaultValue("25") double adxTrend,
    @DefaultValue("20") double adxRange,
    @DefaultValue("0.05") double minSlopePct,
    @DefaultValue("50") double narrowBandPercentile,
    @DefaultValue("95") double chaoticAtrPercentile,
    @DefaultValue("90") double chaoticExitPercentile,
    @DefaultValue("3.0") double shockRangeAtr,
    @DefaultValue("1.0") double gapAtr,
    @DefaultValue("3") int chaoticCooldownBars,
    @DefaultValue("48") int walkBars) {

  /** Validates that the thresholds leave a hysteresis band. */
  public RegimeSettings {
    if (adxRange > adxTrend || chaoticExitPercentile > chaoticAtrPercentile || walkBars < 1) {
      throw new IllegalArgumentException(
          "Need adxRange <= adxTrend, chaoticExitPercentile <= chaoticAtrPercentile, walkBars >= 1");
    }
  }

  /** Returns the default settings, for tests. */
  public static RegimeSettings defaults() {
    return new RegimeSettings(25, 20, 0.05, 50, 95, 90, 3.0, 1.0, 3, 48);
  }
}
