package ai.tradepilot.journal.performance;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * How the autopilot's closed trades did in a period. Money is in the settlement asset (USD on Delta
 * India) and is after fees.
 *
 * @param since start of the period, or null for all time
 * @param trades closed trades
 * @param wins trades that made money
 * @param losses trades that lost money or broke even
 * @param winRatePct wins as a percentage of trades, or null with no trades
 * @param netPnl total result
 * @param fees total fees paid
 * @param averageWin average winning trade, or null with no wins
 * @param averageLoss average losing trade (negative), or null with no losses
 * @param expectancy average result per trade, the number that must be positive before real money
 * @param expectancyR average result per trade in R (risk taken), or null when risk was not recorded
 * @param profitFactor money won divided by money lost, or null with no losing trades
 * @param bestTrade largest single result, or null with no trades
 * @param worstTrade smallest single result, or null with no trades
 * @param maxDrawdown largest fall from a high point of the running result
 * @param maxDrawdownPct that fall as a percentage of the balance at the high point, or null when
 *     the balance was not recorded
 * @param longestWinStreak most wins in a row
 * @param longestLossStreak most losses in a row
 * @param currentStreak wins (positive) or losses (negative) in a row at the end of the period
 * @param bySymbol the same numbers split per instrument
 * @param equityCurve running result after each trade, for the chart
 * @param discipline how the safety rules behaved
 * @param mode the account's trading mode now, {@code PAPER} or {@code EXCHANGE} (R10): this report
 *     covers exchange trades only; paper results are in the scorecard
 * @param feesUnknown closed trades whose fees were not recorded; {@code fees} leaves them out
 *     instead of counting them as zero
 * @param bySide the same numbers split into buys ({@code LONG}) and sells ({@code SHORT}), always
 *     both rows, so the counts add up to {@code trades} (ADR-0055 amendment 1)
 * @param byMarketKind the same numbers split by the kind of market when the trade was decided
 *     ({@code TRENDING_UP}, {@code TRENDING_DOWN}, {@code RANGING}, {@code CHAOTIC}, or {@code
 *     UNKNOWN} when the read did not record one), only kinds that had trades
 */
public record PerformanceReport(
    Instant since,
    int trades,
    int wins,
    int losses,
    Double winRatePct,
    BigDecimal netPnl,
    BigDecimal fees,
    BigDecimal averageWin,
    BigDecimal averageLoss,
    BigDecimal expectancy,
    Double expectancyR,
    Double profitFactor,
    BigDecimal bestTrade,
    BigDecimal worstTrade,
    BigDecimal maxDrawdown,
    Double maxDrawdownPct,
    int longestWinStreak,
    int longestLossStreak,
    int currentStreak,
    List<SymbolLine> bySymbol,
    List<EquityPoint> equityCurve,
    DisciplineRecord discipline,
    String mode,
    int feesUnknown,
    List<GroupLine> bySide,
    List<GroupLine> byMarketKind) {

  /** The market-kind key used when a trade's read did not record one. */
  public static final String UNKNOWN_KIND = "UNKNOWN";

  /**
   * One group's share of the result: buys or sells, or one kind of market. Money is after fees and
   * in the settlement asset, so BTC and gold trades can be added together here (raw price points
   * never are).
   *
   * @param key the group: {@code LONG}/{@code SHORT}, or a market kind
   * @param trades closed trades in the group
   * @param wins trades that made money
   * @param winRatePct wins as a percentage of trades, or null when the group had none
   * @param netPnl total result
   * @param expectancy average result per trade, or null when the group had none
   */
  public record GroupLine(
      String key,
      int trades,
      int wins,
      Double winRatePct,
      BigDecimal netPnl,
      BigDecimal expectancy) {}

  /**
   * One instrument's share of the result.
   *
   * @param symbol instrument
   * @param trades closed trades
   * @param winRatePct wins as a percentage
   * @param netPnl total result
   * @param expectancy average result per trade
   */
  public record SymbolLine(
      String symbol, int trades, double winRatePct, BigDecimal netPnl, BigDecimal expectancy) {}

  /**
   * The running result after one trade.
   *
   * @param at when the trade closed
   * @param tradeId the trade
   * @param cumulativePnl total result up to and including it
   */
  public record EquityPoint(Instant at, long tradeId, BigDecimal cumulativePnl) {}
}
