package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.engine.SimulatedTrade.Exit;
import java.util.ArrayList;
import java.util.List;

/**
 * Replays one strategy, or the strategies of a regime playbook, over {@link Bars} quickly, for the
 * strategy search (ADR-0030, ADR-0032).
 *
 * <p>Rules, chosen to never flatter a strategy:
 *
 * <ul>
 *   <li>A signal is known at its candle's close; the entry is a market order at the next candle's
 *       open, paying half the spread, slippage and the taker fee.
 *   <li>Candles do not say whether the high or the low came first, so when one candle reaches both
 *       the stop and the target, the stop wins.
 *   <li>A stop the price gapped through fills at the candle's open, not at the stop, and a stop
 *       slips further in proportion to the average true range (ADR-0067).
 *   <li>A target fills only when the price trades a little beyond it (ADR-0067).
 *   <li>Perpetual funding is settled for every funding time the trade is open over (ADR-0067).
 *   <li>A move of the stop to break-even counts only from the next candle.
 *   <li>One trade at a time; the account's limits (trades per day, daily loss, break after a losing
 *       streak) and market hours apply as they do live.
 * </ul>
 *
 * <p>Results are in R after fees, so they do not depend on position size: a trade that risks 1% of
 * the balance and makes 1.5R adds 1.5% to it.
 */
public final class FastSimulator {

  private FastSimulator() {}

  /**
   * Replays a strategy.
   *
   * @param bars the candles
   * @param signals {@code +1}, {@code -1} or {@code 0} per candle, known at the candle's close
   * @param exit stop, target, break-even and time stop
   * @param costs fees and slippage
   * @param rules discipline limits and market hours
   * @param from first candle index whose signal may trade
   * @return trades, oldest first
   */
  public static List<SimulatedTrade> run(
      Bars bars, byte[] signals, ExitPlan exit, CostModel costs, TradingRules rules, int from) {
    return run(bars, signals, new ExitPlan[] {exit}, costs, rules, from);
  }

  /**
   * Replays several strategies that share one account, as a regime playbook does (ADR-0032): each
   * signal says which strategy made it, and the trade it opens follows that strategy's exit plan.
   * Still one trade at a time, with one set of account limits.
   *
   * @param bars the candles
   * @param signals per candle {@code +k} (long) or {@code -k} (short) for the strategy whose exit
   *     plan is {@code exits[k - 1]}, or {@code 0}
   * @param exits exit plans, one per strategy
   * @param costs fees and slippage
   * @param rules discipline limits and market hours
   * @param from first candle index whose signal may trade
   * @return trades, oldest first
   */
  public static List<SimulatedTrade> run(
      Bars bars, byte[] signals, ExitPlan[] exits, CostModel costs, TradingRules rules, int from) {
    return run(bars, signals, exits, costs, rules, from, null);
  }

  /**
   * Replays several strategies that share one account, with fast-market stop slippage.
   *
   * @param bars the candles
   * @param signals per candle {@code +k}, {@code -k} or {@code 0}, as in {@link #run(Bars, byte[],
   *     ExitPlan[], CostModel, TradingRules, int)}
   * @param exits exit plans, one per strategy
   * @param costs fees, spread, slippage and funding
   * @param rules discipline limits and market hours
   * @param from first candle index whose signal may trade
   * @param atr average true range per candle for {@link CostModel#stopSlipAtr()}; {@code null} for
   *     none
   * @return trades, oldest first
   */
  public static List<SimulatedTrade> run(
      Bars bars,
      byte[] signals,
      ExitPlan[] exits,
      CostModel costs,
      TradingRules rules,
      int from,
      double[] atr) {
    if (atr != null && atr.length != bars.size()) {
      throw new IllegalArgumentException("One ATR value per candle is required");
    }
    if (signals.length != bars.size()) {
      throw new IllegalArgumentException("One signal per candle is required");
    }
    if (exits.length == 0 || exits.length > Byte.MAX_VALUE) {
      throw new IllegalArgumentException("Between 1 and 127 exit plans are required");
    }
    ExitPlan exit = exits[0];
    List<SimulatedTrade> trades = new ArrayList<>();
    int n = bars.size();
    double slip = costs.marketFillCost();
    double through = costs.targetThroughPoints();

    // Open trade.
    int dir = 0;
    double entry = 0;
    double entryFee = 0;
    double stop = 0;
    double target = 0;
    long entryTime = 0;
    int entryIndex = 0;
    boolean breakEven = false;
    boolean breakEvenNext = false;

    // Discipline bookkeeping.
    long day = Long.MIN_VALUE;
    int entriesToday = 0;
    // The day's net result in R, losses positive: wins offset losses, as the live discipline layer
    // counts the day's realised profit (R12 parity, DisciplineRules.lossLimitHit).
    double lossToday = 0;
    int streak = 0;
    long cooldownUntil = Long.MIN_VALUE;

    int pending = 0;
    for (int i = Math.max(from, 0); i < n; i++) {
      // 1. Fill a pending entry at this candle's open.
      if (pending != 0 && dir == 0) {
        dir = Integer.signum(pending);
        exit = exits[Math.abs(pending) - 1];
        entry = bars.open(i) + dir * slip;
        entryFee = costs.fee(entry, false);
        stop = entry - dir * exit.stopPoints();
        target = entry + dir * exit.targetPoints();
        entryTime = bars.openTime(i);
        entryIndex = i;
        breakEven = false;
        breakEvenNext = false;
        entriesToday++;
      }
      pending = 0;

      // 2. Manage the open trade on this candle.
      if (dir != 0) {
        if (breakEvenNext) {
          stop = entry;
          breakEven = true;
          breakEvenNext = false;
        }
        double lo = bars.low(i);
        double hi = bars.high(i);
        double open = bars.open(i);
        double exitPrice = Double.NaN;
        Exit reason = null;
        boolean maker = false;
        double exitSlip = slip;
        boolean stopHit = dir > 0 ? lo <= stop : hi >= stop;
        boolean targetHit = dir > 0 ? hi >= target + through : lo <= target - through;
        if (stopHit) {
          boolean gapped = dir > 0 ? open < stop : open > stop;
          double fast = atr == null || Double.isNaN(atr[i]) ? 0 : costs.stopSlipAtr() * atr[i];
          exitSlip = slip + fast;
          exitPrice = (gapped ? open : stop) - dir * exitSlip;
          reason = breakEven ? Exit.BREAK_EVEN : Exit.STOP;
        } else if (targetHit) {
          exitPrice = target;
          maker = true;
          exitSlip = 0;
          reason = Exit.TARGET;
        } else if (i - entryIndex + 1 >= exit.timeStopBars()) {
          exitPrice = bars.close(i) - dir * slip;
          reason = Exit.TIME;
        } else if (i == n - 1) {
          exitPrice = bars.close(i) - dir * slip;
          reason = Exit.END_OF_DATA;
        }
        if (reason != null) {
          long exitTime = bars.closeTime(i);
          double funding = costs.funding().paid(dir, entryTime, exitTime, entry);
          double cost = entryFee + costs.fee(exitPrice, maker) + funding;
          double points = dir * (exitPrice - entry) - cost;
          double r = points / exit.stopPoints();
          // Price lost to spread and slippage on both fills, measured against a perfect fill.
          double fillLoss = dir * (entry - bars.open(entryIndex)) + exitSlip;
          double costR = (cost + fillLoss) / exit.stopPoints();
          trades.add(
              new SimulatedTrade(dir, entryTime, exitTime, entry, exitPrice, r, reason, costR));
          long exitDay = rules.day(exitTime);
          if (exitDay != day) {
            day = exitDay;
            entriesToday = 0;
            lossToday = 0;
          }
          lossToday -= r;
          if (r < 0) {
            streak++;
            if (streak >= rules.lossStreak()) {
              cooldownUntil = exitTime + rules.cooldownSeconds();
              streak = 0;
            }
          } else {
            streak = 0;
          }
          dir = 0;
        } else if (!breakEven && exit.breakEvenAtR() > 0) {
          double best = dir > 0 ? hi - entry : entry - lo;
          if (best >= exit.breakEvenAtR() * exit.stopPoints()) {
            breakEvenNext = true;
          }
        }
      }

      // 3. A signal at this close becomes an entry at the next open, if the rules allow it.
      if (dir == 0 && signals[i] != 0 && i + 1 < n) {
        if (Math.abs(signals[i]) > exits.length) {
          throw new IllegalArgumentException("Signal " + signals[i] + " has no exit plan");
        }
        long at = bars.closeTime(i);
        long today = rules.day(at);
        if (today != day) {
          day = today;
          entriesToday = 0;
          lossToday = 0;
        }
        if (entriesToday < rules.maxTradesPerDay()
            && lossToday < rules.dailyLossR()
            && at >= cooldownUntil
            && !rules.marketClosed(at)) {
          pending = signals[i];
        }
      }
    }
    return trades;
  }
}
