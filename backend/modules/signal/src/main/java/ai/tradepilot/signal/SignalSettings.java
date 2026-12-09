package ai.tradepilot.signal;

import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.util.Map;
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
 * @param defaultTimeframe candle size used for an instrument's signals until someone chooses one
 *     (ADR-0025): {@code 15m}, {@code 1h} or {@code 4h}
 * @param defaultTimeframes per-instrument defaults that override {@code defaultTimeframe}, for
 *     example {@code BTCUSD: 15m}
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
    @DefaultValue("0.5") BigDecimal riskPct,
    @DefaultValue("5") BigDecimal maxLeverage,
    @DefaultValue("2500") int lookbackBars,
    @DefaultValue("24") int recentCandles,
    @DefaultValue("1h") String defaultTimeframe,
    Map<String, String> defaultTimeframes) {

  /** Enforces the hard caps from ADR-0014: risk per trade at most 1%, leverage at most 5x. */
  public SignalSettings {
    if (riskPct.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("riskPct is capped at 1% (ADR-0014)");
    }
    if (maxLeverage.compareTo(BigDecimal.valueOf(5)) > 0) {
      throw new IllegalArgumentException("maxLeverage is capped at 5x (ADR-0014)");
    }
    if (minStopAtr.compareTo(maxStopAtr) > 0 || minConviction < 1 || minConviction > 5) {
      throw new IllegalArgumentException("Need minStopAtr <= maxStopAtr and minConviction 1-5");
    }
    Timeframe.fromCode(defaultTimeframe);
    defaultTimeframes = defaultTimeframes == null ? Map.of() : Map.copyOf(defaultTimeframes);
    defaultTimeframes.values().forEach(Timeframe::fromCode);
  }

  /**
   * Returns the default signal candle size of one instrument.
   *
   * @param symbol instrument symbol
   * @return its own default, or the general one
   */
  public Timeframe defaultTimeframeOf(String symbol) {
    return Timeframe.fromCode(defaultTimeframes.getOrDefault(symbol, defaultTimeframe));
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
        24,
        "1h",
        Map.of());
  }
}
