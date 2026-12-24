package ai.tradepilot.tracker.slow;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.slow-trades} (ADR-0130). The rule's numbers are the ones tested
 * on past prices; changing them starts a different, untested rule.
 *
 * @param enabled the starting state of the switch, until the trader changes it on the Trades page
 * @param symbols instruments followed
 * @param lookbackHours a trade starts when a 1 hour candle closes beyond the highest high or lowest
 *     low of this many hours before it
 * @param rangeDays days over which the average day range is measured
 * @param stopRanges distance of the stop, in average day ranges
 * @param targetShare distance of the target, as a share of the stop distance
 * @param costPct round-trip fees and slippage per instrument, in percent of the entry price
 * @param defaultCostPct the same for an instrument not listed in {@code costPct}
 * @param fundingPctPer8h funding assumed paid for every 8 hours held, in percent of the entry price
 */
@ConfigurationProperties("tradepilot.slow-trades")
public record SlowTradeSettings(
    boolean enabled,
    List<String> symbols,
    int lookbackHours,
    int rangeDays,
    BigDecimal stopRanges,
    BigDecimal targetShare,
    Map<String, BigDecimal> costPct,
    BigDecimal defaultCostPct,
    BigDecimal fundingPctPer8h) {

  /** Hours in a day, the window of one day range. */
  static final int DAY = 24;

  /** Applies the tested values to anything missing and rejects impossible ones. */
  public SlowTradeSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    lookbackHours = lookbackHours == 0 ? 120 : lookbackHours;
    rangeDays = rangeDays == 0 ? 14 : rangeDays;
    stopRanges = stopRanges == null ? new BigDecimal("3") : stopRanges;
    targetShare = targetShare == null ? new BigDecimal("0.5") : targetShare;
    costPct = costPct == null ? Map.of() : Map.copyOf(costPct);
    defaultCostPct = defaultCostPct == null ? new BigDecimal("0.14") : defaultCostPct;
    fundingPctPer8h = fundingPctPer8h == null ? new BigDecimal("0.01") : fundingPctPer8h;
    if (lookbackHours < 1
        || rangeDays < 1
        || stopRanges.signum() <= 0
        || targetShare.signum() <= 0) {
      throw new IllegalArgumentException(
          "tradepilot.slow-trades needs positive lookback-hours, range-days, stop-ranges and"
              + " target-share");
    }
  }

  /**
   * Candles needed up to and including the breakout candle before the rule can judge it.
   *
   * @return the number of 1 hour candles
   */
  public int candlesNeeded() {
    return Math.max(lookbackHours + 1, rangeDays * DAY + DAY - 1);
  }

  /**
   * Round-trip cost of an instrument.
   *
   * @param symbol the instrument
   * @return percent of the entry price
   */
  public BigDecimal costPct(String symbol) {
    return costPct.getOrDefault(symbol, defaultCostPct);
  }
}
