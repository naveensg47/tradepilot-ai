package ai.tradepilot.signal;

import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Signal rules, bound from {@code tradepilot.signal.*}. These numbers are part of the strategy: a
 * change is a new strategy version that must be proven again (ADR-0014).
 *
 * @param minConviction AI conviction below this is skipped
 * @param minRewardToRisk reward to the nearest opposing swing level divided by risk; below this is
 *     skipped
 * @param maxRewardToRisk reward-to-risk reported when there is no opposing level (fresh high or
 *     low), and the farthest target
 * @param stopBufferAtr the stop sits this many ATRs beyond the swing level
 * @param minStopAtr the stop is never closer than this many ATRs (noise would hit it)
 * @param maxStopAtr the stop is never farther than this many ATRs (risk too spread out)
 * @param openRoomAtr less room than this to the opposing swing level means the price is at a fresh
 *     extreme, treated as open room
 * @param referenceEquity equity used to show a size on each signal until accounts trade (Phase 2c)
 * @param riskPct percent of equity risked per trade
 * @param maxLeverage largest allowed notional as a multiple of equity
 * @param lookbackBars candles loaded per analysis (90 days of 1h candles plus warm-up)
 * @param recentCandles candles shown to the AI as recent price action
 *     <p>The trader's trading style (ADR-0029) replaces the conviction, reward-to-risk and stop
 *     values for each instrument: see {@link #withStyle}.
 */
@ConfigurationProperties("tradepilot.signal")
public record SignalSettings(
    @DefaultValue("3") int minConviction,
    @DefaultValue("1.5") BigDecimal minRewardToRisk,
    @DefaultValue("3.0") BigDecimal maxRewardToRisk,
    @DefaultValue("0.25") BigDecimal stopBufferAtr,
    @DefaultValue("1.0") BigDecimal minStopAtr,
    @DefaultValue("3.0") BigDecimal maxStopAtr,
    @DefaultValue("0.5") BigDecimal openRoomAtr,
    @DefaultValue("10000") BigDecimal referenceEquity,
    @DefaultValue("3") BigDecimal riskPct,
    @DefaultValue("5") BigDecimal maxLeverage,
    @DefaultValue("2500") int lookbackBars,
    @DefaultValue("24") int recentCandles) {

  /** Largest risk per trade any setting may hold, in percent (ADR-0038). */
  public static final BigDecimal MAX_RISK_PCT = BigDecimal.valueOf(50);

  /** Largest leverage any setting may hold (ADR-0038). */
  public static final BigDecimal MAX_LEVERAGE = BigDecimal.valueOf(50);

  /** Enforces the outer limits (ADR-0038): risk per trade at most 50%, leverage at most 50x. */
  public SignalSettings {
    if (riskPct.compareTo(MAX_RISK_PCT) > 0) {
      throw new IllegalArgumentException("riskPct is capped at 50% (ADR-0038)");
    }
    if (maxLeverage.compareTo(MAX_LEVERAGE) > 0) {
      throw new IllegalArgumentException("maxLeverage is capped at 50x (ADR-0038)");
    }
    if (minStopAtr.compareTo(maxStopAtr) > 0 || minConviction < 1 || minConviction > 5) {
      throw new IllegalArgumentException("Need minStopAtr <= maxStopAtr and minConviction 1-5");
    }
  }

  /**
   * Returns these settings with one trading style's entry, stop and reward rules (ADR-0029). Risk,
   * leverage and sizing stay as they are: no style can loosen them.
   *
   * @param style the style's profile
   * @return the combined settings
   */
  public SignalSettings withStyle(StyleProfile style) {
    return new SignalSettings(
        style.minConviction(),
        style.minRewardToRisk(),
        maxRewardToRisk,
        style.stopBufferAtr(),
        style.minStopAtr(),
        style.maxStopAtr(),
        openRoomAtr,
        referenceEquity,
        riskPct,
        maxLeverage,
        lookbackBars,
        recentCandles);
  }

  /** Returns the default rules, for tests. */
  public static SignalSettings defaults() {
    return new SignalSettings(
        3,
        new BigDecimal("1.5"),
        new BigDecimal("3.0"),
        new BigDecimal("0.25"),
        new BigDecimal("1.0"),
        new BigDecimal("3.0"),
        new BigDecimal("0.5"),
        new BigDecimal("10000"),
        new BigDecimal("0.5"),
        new BigDecimal("5"),
        2500,
        24);
  }
}
