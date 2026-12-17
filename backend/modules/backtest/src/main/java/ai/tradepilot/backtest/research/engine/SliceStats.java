package ai.tradepilot.backtest.research.engine;

import java.util.List;

/**
 * Headline numbers of research trades in one time window, all after fees and in R (ADR-0030).
 *
 * @param trades trades entered in the window
 * @param wins trades with a positive result
 * @param winRatePct wins in percent of trades; zero without trades
 * @param totalR sum of results
 * @param avgR mean result per trade (expectancy); zero without trades
 * @param profitFactor winning R divided by losing R; {@code null} without losing trades
 * @param maxDrawdownR largest fall of cumulative R from a peak
 * @param longestLosingStreak most losses in a row
 * @param returnPct balance change when each trade risks {@code riskPct} percent, compounded
 * @param maxDrawdownPct largest fall of that balance from a peak, percent
 */
public record SliceStats(
    int trades,
    int wins,
    double winRatePct,
    double totalR,
    double avgR,
    Double profitFactor,
    double maxDrawdownR,
    int longestLosingStreak,
    double returnPct,
    double maxDrawdownPct) {

  /**
   * Computes the numbers for trades entered in {@code [fromEpoch, toEpoch)}.
   *
   * @param all trades, oldest first
   * @param fromEpoch window start, epoch seconds
   * @param toEpoch window end, epoch seconds
   * @param riskPct risk per trade, percent of the balance
   * @return the numbers
   */
  public static SliceStats of(
      List<SimulatedTrade> all, long fromEpoch, long toEpoch, double riskPct) {
    return of(all, fromEpoch, toEpoch, riskPct, Long.MAX_VALUE);
  }

  /**
   * Computes the numbers for trades entered in {@code [fromEpoch, toEpoch)} that also ended by
   * {@code exitBy} (R12). Training results use the training cutoff here: a trade entered just
   * before the cutoff but closed on later candles would let the unseen months change a training
   * result, and so which strategies are chosen. Such a trade counts in neither part's choice.
   *
   * @param all trades, oldest first
   * @param fromEpoch window start, epoch seconds
   * @param toEpoch window end, epoch seconds
   * @param riskPct risk per trade, percent of the balance
   * @param exitBy latest exit time counted, epoch seconds (inclusive)
   * @return the numbers
   */
  public static SliceStats of(
      List<SimulatedTrade> all, long fromEpoch, long toEpoch, double riskPct, long exitBy) {
    int n = 0;
    int wins = 0;
    double total = 0;
    double won = 0;
    double lost = 0;
    double peakR = 0;
    double ddR = 0;
    int streak = 0;
    int longest = 0;
    double equity = 1;
    double peakEquity = 1;
    double ddPct = 0;
    for (SimulatedTrade t : all) {
      if (t.entryTime() < fromEpoch || t.entryTime() >= toEpoch || t.exitTime() > exitBy) {
        continue;
      }
      n++;
      total += t.r();
      if (t.r() > 0) {
        wins++;
        won += t.r();
        streak = 0;
      } else {
        lost -= t.r();
        streak++;
        longest = Math.max(longest, streak);
      }
      peakR = Math.max(peakR, total);
      ddR = Math.max(ddR, peakR - total);
      equity *= Math.max(0, 1 + riskPct / 100 * t.r());
      peakEquity = Math.max(peakEquity, equity);
      ddPct = Math.max(ddPct, (peakEquity - equity) / peakEquity * 100);
    }
    return new SliceStats(
        n,
        wins,
        n == 0 ? 0 : 100.0 * wins / n,
        total,
        n == 0 ? 0 : total / n,
        lost == 0 ? null : won / lost,
        ddR,
        longest,
        (equity - 1) * 100,
        ddPct);
  }
}
