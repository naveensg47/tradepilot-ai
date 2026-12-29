package ai.tradepilot.journal.owntrades;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What the trader's own trades show. Money is in dollars; every result is after fees and funding.
 *
 * @param files kinds of file the report is made from
 * @param from first trade opened
 * @param to last trade closed
 * @param totals the main numbers
 * @param habits every check, costliest first
 * @param splits the same trades split by market, side, time of day, weekday, time held and size;
 *     the key is the split's name
 * @param trades every finished trade, newest first
 * @param stillOpen markets with a trade that was still open; it is not counted
 * @param skipped markets left out because they are not futures
 * @param accountDifference dollars by which the rebuilt results differ from Asset History; {@code
 *     null} when they cannot be compared
 */
public record OwnTradesReport(
    List<HistoryFileKind> files,
    Instant from,
    Instant to,
    Totals totals,
    List<Habit> habits,
    Map<Split, List<GroupLine>> splits,
    List<TradeLine> trades,
    List<String> stillOpen,
    List<String> skipped,
    BigDecimal accountDifference) {

  /** Ways to split the trades. */
  public enum Split {
    /** By instrument. */
    MARKET,
    /** Buys and sells. */
    SIDE,
    /** Four-hour blocks of the Indian day in which the trade was opened. */
    HOUR,
    /** Indian weekday on which the trade was opened. */
    WEEKDAY,
    /** How long the trade was open. */
    HELD,
    /** Position value against the account balance. */
    SIZE
  }

  /**
   * The main numbers.
   *
   * @param trades finished trades
   * @param wins trades that made money after costs
   * @param gross result before costs
   * @param fees trading and liquidation fees
   * @param funding funding received or paid
   * @param net result after all costs
   * @param averageWin average winning trade, or {@code null} without one
   * @param averageLoss average losing trade (negative), or {@code null} without one
   * @param tradingDays Indian days with at least one new trade
   * @param mostTradesInADay trades opened on the busiest day
   * @param typicalMinutesWon middle holding time of winners in minutes, or {@code null}
   * @param typicalMinutesLost middle holding time of losers in minutes, or {@code null}
   * @param typicalTimesBalance middle position value against the balance, or {@code null}
   * @param typicalFeePct middle share of the balance one trade paid in fees, in percent, or {@code
   *     null}
   * @param typicalLossPct middle share of the balance one losing trade took, in percent, or {@code
   *     null}
   * @param deposited dollars paid into the account, or {@code null} without Asset History
   * @param withdrawn dollars taken out, or {@code null} without Asset History
   */
  public record Totals(
      int trades,
      int wins,
      BigDecimal gross,
      BigDecimal fees,
      BigDecimal funding,
      BigDecimal net,
      BigDecimal averageWin,
      BigDecimal averageLoss,
      int tradingDays,
      int mostTradesInADay,
      Double typicalMinutesWon,
      Double typicalMinutesLost,
      Double typicalTimesBalance,
      Double typicalFeePct,
      Double typicalLossPct,
      BigDecimal deposited,
      BigDecimal withdrawn) {}

  /** What a check found. */
  public enum Finding {
    /** These trades lost money, and did worse than the others. */
    COSTLY,
    /** No sign that it costs money. */
    FINE,
    /** Too few such trades to say anything. */
    TOO_FEW,
    /** The file this check needs was not uploaded, or does not cover the trades. */
    NOT_CHECKED
  }

  /**
   * One checked habit. The words are made by the web page from {@code key}.
   *
   * @param key which habit
   * @param finding what was found
   * @param trades trades with this habit
   * @param cost dollars it cost, zero unless {@link Finding#COSTLY}
   * @param average average result of the trades with this habit, or {@code null} without any
   * @param averageOthers average result of all other trades, or {@code null} without any; for
   *     {@link HabitKey#BIG_LOSSES} the average win
   * @param couldBeChance whether a gap this large between the two averages is common by luck alone;
   *     always false where nothing is compared
   */
  public record Habit(
      HabitKey key,
      Finding finding,
      int trades,
      BigDecimal cost,
      BigDecimal average,
      BigDecimal averageOthers,
      boolean couldBeChance) {}

  /**
   * One row of a split.
   *
   * @param key the group: a market, or a fixed name such as {@code LONG} or {@code H08}
   * @param trades trades in it
   * @param wins how many made money
   * @param net total result
   * @param average average result
   */
  public record GroupLine(String key, int trades, int wins, BigDecimal net, BigDecimal average) {}

  /**
   * One trade as the page lists it.
   *
   * @param contract the market
   * @param side {@code LONG} or {@code SHORT}
   * @param openedAt when it was opened
   * @param closedAt when it was closed
   * @param entryPrice average entry
   * @param exitPrice average exit
   * @param largestValue largest position value in dollars
   * @param timesBalance position value against the balance, or {@code null}
   * @param fees fees paid
   * @param net result after costs
   * @param habits habits this trade showed, costly or not
   */
  public record TradeLine(
      String contract,
      String side,
      Instant openedAt,
      Instant closedAt,
      BigDecimal entryPrice,
      BigDecimal exitPrice,
      BigDecimal largestValue,
      Double timesBalance,
      BigDecimal fees,
      BigDecimal net,
      List<HabitKey> habits) {}
}
