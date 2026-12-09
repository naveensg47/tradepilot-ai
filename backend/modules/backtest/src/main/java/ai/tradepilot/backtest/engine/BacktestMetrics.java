package ai.tradepilot.backtest.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The headline numbers of one backtest, all after fees.
 *
 * @param trades closed trades
 * @param wins trades with a profit
 * @param losses trades with a loss (break-even trades that lost only fees count here)
 * @param winRatePct wins in percent of trades, {@code null} without trades
 * @param startingEquity balance at the start
 * @param endingEquity balance at the end
 * @param netPnl profit after fees
 * @param fees all fees paid
 * @param returnPct net profit in percent of the starting balance
 * @param maxDrawdownPct largest fall from a peak of the balance, percent of that peak
 * @param profitFactor gross profit divided by gross loss, {@code null} without losses
 * @param averageR mean result per trade in R (the expectancy), {@code null} without trades
 * @param bestTrade largest profit, {@code null} without trades
 * @param worstTrade largest loss, {@code null} without trades
 * @param longestLosingStreak most losses in a row
 * @param exitReasons how many trades ended for each reason
 */
public record BacktestMetrics(
    int trades,
    int wins,
    int losses,
    BigDecimal winRatePct,
    BigDecimal startingEquity,
    BigDecimal endingEquity,
    BigDecimal netPnl,
    BigDecimal fees,
    BigDecimal returnPct,
    BigDecimal maxDrawdownPct,
    BigDecimal profitFactor,
    BigDecimal averageR,
    BigDecimal bestTrade,
    BigDecimal worstTrade,
    int longestLosingStreak,
    Map<BacktestExitReason, Integer> exitReasons) {

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  /**
   * Computes the metrics.
   *
   * @param trades closed trades, oldest first
   * @param startingEquity balance at the start
   * @param curve balance after each trade, oldest first, starting with the opening balance
   * @return the metrics
   */
  public static BacktestMetrics of(
      List<BacktestTrade> trades, BigDecimal startingEquity, List<EquityPoint> curve) {
    int wins = 0;
    int losses = 0;
    int streak = 0;
    int longest = 0;
    BigDecimal net = BigDecimal.ZERO;
    BigDecimal fees = BigDecimal.ZERO;
    BigDecimal grossWin = BigDecimal.ZERO;
    BigDecimal grossLoss = BigDecimal.ZERO;
    BigDecimal sumR = BigDecimal.ZERO;
    BigDecimal best = null;
    BigDecimal worst = null;
    Map<BacktestExitReason, Integer> reasons = new EnumMap<>(BacktestExitReason.class);
    for (BacktestTrade t : trades) {
      net = net.add(t.pnl());
      fees = fees.add(t.fees());
      sumR = sumR.add(t.rMultiple());
      reasons.merge(t.exitReason(), 1, Integer::sum);
      best = best == null ? t.pnl() : best.max(t.pnl());
      worst = worst == null ? t.pnl() : worst.min(t.pnl());
      if (t.pnl().signum() > 0) {
        wins++;
        grossWin = grossWin.add(t.pnl());
        streak = 0;
      } else {
        losses++;
        grossLoss = grossLoss.add(t.pnl().negate());
        streak++;
        longest = Math.max(longest, streak);
      }
    }
    int n = trades.size();
    return new BacktestMetrics(
        n,
        wins,
        losses,
        n == 0 ? null : pct(BigDecimal.valueOf(wins), BigDecimal.valueOf(n)),
        startingEquity,
        startingEquity.add(net),
        net,
        fees,
        pct(net, startingEquity),
        maxDrawdownPct(curve),
        grossLoss.signum() == 0 ? null : grossWin.divide(grossLoss, 2, RoundingMode.HALF_UP),
        n == 0 ? null : sumR.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP),
        best,
        worst,
        longest,
        reasons);
  }

  /** Largest fall from a running peak, in percent of that peak. */
  static BigDecimal maxDrawdownPct(List<EquityPoint> curve) {
    BigDecimal peak = null;
    BigDecimal worst = BigDecimal.ZERO;
    for (EquityPoint p : curve) {
      peak = peak == null ? p.equity() : peak.max(p.equity());
      if (peak.signum() > 0) {
        worst = worst.max(pct(peak.subtract(p.equity()), peak));
      }
    }
    return worst;
  }

  /** {@code part / whole} in percent, two decimals. */
  private static BigDecimal pct(BigDecimal part, BigDecimal whole) {
    return part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP);
  }
}
