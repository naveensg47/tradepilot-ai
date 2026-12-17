package ai.tradepilot.backtest.dayreplay;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Actual against hypothetical for one plan of a replayed day (R17, ADR-0088): what the plan rule
 * would have done if left to run to expiry (the trade-map replay, after costs) next to what the
 * account's trade from that plan really did.
 *
 * @param planId the plan
 * @param direction LONG or SHORT
 * @param planStatus how the plan really ended (FIRED, EXPIRED, REPLACED, WAITING)
 * @param hypothetical the replay's outcome, or {@code null} when not replayed
 * @param hypotheticalR the replay's result in R after costs, or {@code null}
 * @param tradeId the account's trade from this plan, or {@code null} when none was sent
 * @param tradeStatus that trade's status, or {@code null}
 * @param actualR that trade's result in R (exit against entry, over the distance from the entry to
 *     the plan's own stop, so a trailed stop does not change the yardstick; before fees), or {@code
 *     null} while open or without a trade
 * @param actualPnl that trade's result after fees, or {@code null}
 */
public record PlanComparison(
    long planId,
    String direction,
    String planStatus,
    String hypothetical,
    Double hypotheticalR,
    Long tradeId,
    String tradeStatus,
    Double actualR,
    BigDecimal actualPnl) {

  /**
   * One row per plan of the day, in the day's plan order.
   *
   * @param day the full day (never an as-of cut: the hypothetical reads later candles)
   * @return the rows
   */
  public static List<PlanComparison> of(DayReplay day) {
    Map<Long, DayTrade> byPlan = new HashMap<>();
    for (DayTrade t : day.trades()) {
      if (t.planId() != null) {
        byPlan.putIfAbsent(t.planId(), t);
      }
    }
    List<PlanComparison> rows = new ArrayList<>();
    for (DayReplay.PlanView v : day.plans()) {
      DayPlan p = v.plan();
      DayTrade t = byPlan.get(p.id());
      rows.add(
          new PlanComparison(
              p.id(),
              p.direction().name(),
              p.status(),
              v.whatIf(),
              v.whatIfR(),
              t == null ? null : t.id(),
              t == null ? null : t.status(),
              t == null ? null : actualR(t, p.stop()),
              t == null ? null : t.pnl()));
    }
    return rows;
  }

  /**
   * The trade's result in R before fees, or {@code null} while it has no exit.
   *
   * @param t the trade
   * @param planStop the plan's stop, the yardstick for one R
   * @return the result in R
   */
  static Double actualR(DayTrade t, double planStop) {
    if (t.entryPrice() == null || t.exitPrice() == null || !(planStop > 0)) {
      return null;
    }
    BigDecimal risk = t.entryPrice().subtract(BigDecimal.valueOf(planStop)).abs();
    if (risk.signum() == 0) {
      return null;
    }
    BigDecimal move = t.exitPrice().subtract(t.entryPrice());
    if ("SHORT".equals(t.direction())) {
      move = move.negate();
    }
    return move.divide(risk, MathContext.DECIMAL64).setScale(4, RoundingMode.HALF_UP).doubleValue();
  }
}
