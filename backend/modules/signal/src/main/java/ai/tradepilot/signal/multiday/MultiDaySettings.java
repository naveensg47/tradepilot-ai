package ai.tradepilot.signal.multiday;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.multi-day} (ADR-0130, ADR-0145). The rule's numbers are the ones
 * tested on past prices; changing them starts a different, untested rule.
 *
 * @param enabled the starting state of the switch, until the trader changes it on the Trades page
 * @param symbols instruments followed
 * @param maxOpen most multi-day trades open at once over all instruments; an exchange account holds
 *     one trade per market, so 2 lets both markets run
 * @param lookbackHours a trade starts when a 1 hour candle closes beyond the highest high or lowest
 *     low of this many hours before it
 * @param trendDays days of the average price that tells the trend; buys only start above it, sells
 *     only below it
 * @param rangeDays days over which the average day range is measured
 * @param stopRanges distance of the stop, in average day ranges
 * @param targetShare distance of the target, as a multiple of the stop distance
 */
@ConfigurationProperties("tradepilot.multi-day")
public record MultiDaySettings(
    boolean enabled,
    List<String> symbols,
    int maxOpen,
    int lookbackHours,
    int trendDays,
    int rangeDays,
    BigDecimal stopRanges,
    BigDecimal targetShare) {

  /** Hours in a day, the window of one day range. */
  static final int DAY = 24;

  /** Applies the tested values to anything missing and rejects impossible ones. */
  public MultiDaySettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    maxOpen = maxOpen == 0 ? 2 : maxOpen;
    lookbackHours = lookbackHours == 0 ? 120 : lookbackHours;
    trendDays = trendDays == 0 ? 50 : trendDays;
    rangeDays = rangeDays == 0 ? 14 : rangeDays;
    stopRanges = stopRanges == null ? BigDecimal.ONE : stopRanges;
    targetShare = targetShare == null ? new BigDecimal("2") : targetShare;
    if (maxOpen < 1
        || lookbackHours < 1
        || trendDays < 1
        || rangeDays < 1
        || stopRanges.signum() <= 0
        || targetShare.signum() <= 0) {
      throw new IllegalArgumentException(
          "tradepilot.multi-day needs positive max-open, lookback-hours, trend-days, range-days,"
              + " stop-ranges and target-share");
    }
  }

  /**
   * Candles the start prices are worked out from, before the breakout candle.
   *
   * @return the number of 1 hour candles
   */
  public int candlesForRange() {
    return Math.max(lookbackHours, trendDays * DAY);
  }

  /**
   * Candles the rule needs, up to and including the breakout candle.
   *
   * @return the number of 1 hour candles
   */
  public int candlesNeeded() {
    return Math.max(candlesForRange() + 1, rangeDays * DAY + DAY - 1);
  }
}
