package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import java.time.Duration;

/**
 * Follows one trade on 5 minute candles to its stop or its first target, after costs (ADR-0137).
 * Careful on purpose: when one candle holds both, the stop counts. It is a ruler for comparing
 * entries, not the account: the real trade manager takes part profit and moves the stop.
 */
final class TradeFollower {

  /** How a followed trade ended. */
  enum End {
    /** The first target came first. */
    TARGET,
    /** The stop came first. */
    STOP,
    /** Neither came in time; closed at the market. */
    TIME
  }

  /**
   * A finished trade.
   *
   * @param end how it ended
   * @param netR result after costs, in multiples of the risk
   */
  record Result(End end, double netR) {}

  private final Bars bars;
  private final CostModel costs;
  private final long maxHoldSeconds;

  /**
   * @param bars 5 minute candles
   * @param costs fees, spread, slippage and funding
   * @param maxHold longest a trade is held
   */
  TradeFollower(Bars bars, CostModel costs, Duration maxHold) {
    this.bars = bars;
    this.costs = costs;
    this.maxHoldSeconds = maxHold.toSeconds();
  }

  /**
   * Follows a trade.
   *
   * @param index the candle of the entry
   * @param sign 1 for a buy, -1 for a sell
   * @param entry entry price
   * @param risk points from the entry to the stop
   * @param reward points from the entry to the first target
   * @param insideCandle {@code true} when the entry came somewhere inside its candle; the target is
   *     then not counted in that candle, because it may have come before the entry
   * @param atr normal candle range, for slippage at the stop
   * @return the result, or {@code null} when the candles end too early
   */
  Result follow(
      int index,
      int sign,
      double entry,
      double risk,
      double reward,
      boolean insideCandle,
      double atr) {
    double stop = entry - sign * risk;
    double target = entry + sign * reward;
    long entered = bars.openTime(index);
    for (int i = index; i < bars.size(); i++) {
      double worst = sign > 0 ? bars.low(i) : bars.high(i);
      double best = sign > 0 ? bars.high(i) : bars.low(i);
      if ((stop - worst) * sign >= 0) {
        // A gap past the stop fills at the open, not at the stop.
        boolean gap = i > index && (stop - bars.open(i)) * sign > 0;
        double price = (gap ? bars.open(i) : stop) - sign * costs.stopSlipAtr() * atr;
        return result(End.STOP, sign, entry, price, risk, entered, bars.closeTime(i), false);
      }
      boolean counts = i > index || !insideCandle;
      if (counts && (best - target) * sign >= costs.targetThroughPoints()) {
        return result(End.TARGET, sign, entry, target, risk, entered, bars.closeTime(i), true);
      }
      if (bars.closeTime(i) - entered >= maxHoldSeconds) {
        return result(
            End.TIME, sign, entry, bars.close(i), risk, entered, bars.closeTime(i), false);
      }
    }
    return null;
  }

  /** Takes the costs off; only a target is a waiting (maker) order. */
  private Result result(
      End end,
      int sign,
      double entry,
      double exit,
      double risk,
      long from,
      long to,
      boolean maker) {
    double points =
        (exit - entry) * sign
            - costs.fee(entry, false)
            - costs.marketFillCost()
            - costs.fee(exit, maker)
            - (maker ? 0 : costs.marketFillCost())
            - costs.funding().paid(sign, from, to, entry);
    return new Result(end, points / risk);
  }
}
