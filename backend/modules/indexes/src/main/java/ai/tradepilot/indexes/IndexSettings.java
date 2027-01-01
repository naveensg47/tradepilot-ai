package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.indexes} (ADR-0195). The rule's numbers are the ones tested on
 * past prices; changing them starts a different, untested rule.
 *
 * @param enabled whether prices are read and suggestions made
 * @param urlTemplate daily price feed; {@code {symbol}} is replaced by the feed's symbol
 * @param markets the indexes followed
 * @param lookbackDays a day must close beyond the high or low of this many days before it
 * @param trendDays days of the average close that tells the trend
 * @param rangeDays days over which the usual day's move is averaged
 * @param stopRanges distance of the stop, in usual day's moves
 * @param targetShare distance of the target, as a multiple of the stop distance
 * @param costPct charges and slippage of entry and exit together, in percent of the price
 * @param premiumPctPerYear what a futures price loses against the index in a year, in percent: a
 *     buy pays it, a sell earns it
 * @param holidays weekdays on which the exchanges are closed
 */
@ConfigurationProperties("tradepilot.indexes")
public record IndexSettings(
    boolean enabled,
    String urlTemplate,
    List<Market> markets,
    int lookbackDays,
    int trendDays,
    int rangeDays,
    BigDecimal stopRanges,
    BigDecimal targetShare,
    BigDecimal costPct,
    BigDecimal premiumPctPerYear,
    Set<LocalDate> holidays) {

  /**
   * One index.
   *
   * @param key stable name stored in the database, for example {@code NIFTY50}
   * @param name name shown to the trader
   * @param feedSymbol symbol of the price feed
   * @param lotSize units in one futures lot
   */
  public record Market(String key, String name, String feedSymbol, int lotSize) {

    /** Rejects an incomplete market at startup. */
    public Market {
      if (key == null || name == null || feedSymbol == null || lotSize < 1) {
        throw new IllegalArgumentException(
            "A tradepilot.indexes market needs key, name, feed-symbol and lot-size");
      }
    }
  }

  /** Copies the lists and rejects impossible numbers. */
  public IndexSettings {
    markets = markets == null ? List.of() : List.copyOf(markets);
    holidays = holidays == null ? Set.of() : Set.copyOf(holidays);
    if (lookbackDays < 1
        || trendDays < 1
        || rangeDays < 1
        || stopRanges == null
        || stopRanges.signum() <= 0
        || targetShare == null
        || targetShare.signum() <= 0
        || costPct == null
        || costPct.signum() < 0
        || premiumPctPerYear == null) {
      throw new IllegalArgumentException(
          "tradepilot.indexes needs positive lookback-days, trend-days, range-days, stop-ranges and"
              + " target-share, and cost-pct and premium-pct-per-year");
    }
  }

  /**
   * Full days the rule needs, up to and including the day it judges.
   *
   * @return number of days
   */
  int daysNeeded() {
    return Math.max(Math.max(lookbackDays, trendDays), rangeDays) + 1;
  }
}
