package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.research.engine.CostModel;
import java.util.List;

/** Shadow only. A closed break of the three-bar box retires any opposite thesis. */
final class RecoveryReplay {
  private RecoveryReplay() {}

  record Bar(long time, double open, double high, double low, double close) {}

  record Watch(
      long decisionId,
      long source,
      String gate,
      String regime,
      int prior,
      double target,
      double atr,
      double friction) {}

  record Trial(
      Watch watch,
      List<Bar> bars,
      String state,
      int side,
      double level,
      Long trigger,
      Long entry,
      Double price,
      Double stop,
      Double net,
      Double stressed) {}

  /** Unresolved and rejected paths never contribute a zero return. */
  private static Trial pending(
      Watch w, List<Bar> path, String state, int side, double level, Long trigger) {
    return new Trial(w, path, state, side, level, trigger, null, null, null, null, null);
  }

  /** Form the box from closed bars and wait a full bar after the break before entering. */
  static Trial replay(Watch w, List<Bar> path, CostModel costs) {
    double high = Double.NEGATIVE_INFINITY, low = Double.POSITIVE_INFINITY;
    int side = 0;
    Long trigger = null;
    double level = 0;
    for (int i = 0; i < path.size(); i++) {
      Bar b = path.get(i);
      if (b.time() != w.source() + (i - 3) * 300L
          || !(b.low() > 0
              && b.high() >= Math.max(b.open(), b.close())
              && b.low() <= Math.min(b.open(), b.close())))
        return pending(w, path, "GAP", side, level, trigger);
      if (i < 3) {
        high = Math.max(high, b.high());
        low = Math.min(low, b.low());
        continue;
      }
      if (side == 0) {
        side = b.close() > high ? 1 : b.close() < low ? -1 : 0;
        if (side == 0) {
          if (i == 5) return pending(w, path, "EXPIRED", 0, 0, null);
          continue;
        }
        level = side == 1 ? high : low;
        trigger = b.time() + 300;
        if (side * ((side > 0 ? b.high() : b.low()) - level) >= w.target())
          return pending(w, path, "SPENT", side, level, trigger);
        continue;
      }
      if (b.time() == trigger) {
        if (side * (b.close() - level) <= 0)
          return pending(w, path, "FAILED_BREAK", side, level, trigger);
        if (side * ((side > 0 ? b.high() : b.low()) - level) >= w.target())
          return pending(w, path, "SPENT", side, level, trigger);
        continue;
      }
    }
    if (side == 0 || path.getLast().time() <= trigger)
      return pending(w, path, side == 0 ? "WATCHING" : "CONFIRMING", side, level, trigger);
    int first = (int) ((trigger - w.source()) / 300) + 4;
    Bar entry = path.get(first);
    double price = entry.open(), stop = level - side * w.atr() * .25;
    if (side * (price - level) <= 0) return pending(w, path, "FAILED_BREAK", side, level, trigger);
    double room = w.target() - side * (price - level);
    double risk = side * (price - stop);
    double friction =
        Math.max(w.friction(), 2 * (costs.marketFillCost() + costs.fee(price, false)));
    if (room <= 0
        || room - 1.5 * friction < risk + 1.5 * (friction + w.atr() * costs.stopSlipAtr()))
      return pending(w, path, "COST_OR_LATE", side, level, trigger);
    boolean mature = path.size() == 17;
    double target = level + side * w.target();
    return new Trial(
        w,
        path,
        mature ? "SCORED" : "TRACKING",
        side,
        level,
        trigger,
        entry.time(),
        price,
        stop,
        mature ? net(path, first, side, stop, target, w.atr(), costs) : null,
        mature ? net(path, first, side, stop, target, w.atr(), costs.stressed(1.5)) : null);
  }

  /** Compare at the same horizon with stops winning ties and gaps filled at the worse open. */
  private static double net(
      List<Bar> bars, int first, int d, double stop, double target, double atr, CostModel c) {
    var start = bars.get(first);
    double fill = start.open() + d * c.marketFillCost();
    Bar end = bars.getLast();
    double exit = end.close() - d * c.marketFillCost();
    boolean maker = false;
    for (int i = first; i < bars.size(); i++) {
      Bar b = bars.get(i);
      if (d * ((d > 0 ? b.low() : b.high()) - stop) <= 0) {
        end = b;
        exit =
            (d * (b.open() - stop) < 0 ? b.open() : stop)
                - d * (c.marketFillCost() + atr * c.stopSlipAtr());
        break;
      }
      if (d * ((d > 0 ? b.high() : b.low()) - target) >= c.targetThroughPoints()) {
        end = b;
        exit = target;
        maker = true;
        break;
      }
    }
    return d * (exit - fill)
        - c.fee(fill, false)
        - c.fee(exit, maker)
        - c.funding().paid(d, start.time(), end.time() + 300, fill);
  }
}
