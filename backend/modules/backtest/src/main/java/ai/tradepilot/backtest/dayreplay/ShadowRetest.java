package ai.tradepilot.backtest.dayreplay;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;
import java.util.TreeMap;

/** Closed-minute evidence following a recorded chase veto. No simulated orders or fills. */
public record ShadowRetest(String state, Instant observedAt, Double close) {
  static ShadowRetest inspect(DayPlan plan, List<Candle> series, Instant now) {
    String reason = plan.closedDetail();
    Instant skipped = plan.closedAt();
    if (plan.reEntry()
        || !"EXPIRED".equals(plan.status())
        || reason == null
        || !reason.startsWith("The price jumped to ")
        || !reason.endsWith("; not chasing")
        || skipped == null
        || skipped.isBefore(plan.createdAt())
        || skipped.isAfter(now)
        || !skipped.isBefore(plan.expiresAt())) return null;
    int sign = plan.direction().sign();
    double trigger = plan.trigger();
    double reward = (plan.target1() - trigger) * sign;
    if (!(reward > 0 && (trigger - plan.stop()) * sign > 0)) return null;
    // Skip the minute containing the veto. Its extremes may predate the veto.
    Instant start = Timeframe.M1.floor(skipped).plusSeconds(60);
    Instant end = plan.expiresAt().isBefore(now) ? plan.expiresAt() : now;
    Instant limit = Timeframe.M1.floor(end);
    var bars = new TreeMap<Instant, Candle>();
    var duplicates = new java.util.HashSet<Instant>();
    for (Candle c : series) {
      Instant open = c.openTime();
      if (open.isBefore(start)
          || !open.isBefore(limit)
          || !plan.symbol().equals(c.symbol())
          || c.timeframe() != Timeframe.M1) continue;
      if (bars.put(open, c) != null) duplicates.add(open);
    }
    for (Instant at = start; at.isBefore(limit); at = at.plusSeconds(60)) {
      Candle bar = bars.get(at);
      Instant observed = at.plusSeconds(60);
      if (bar == null || duplicates.contains(at))
        return new ShadowRetest("DATA_GAP", observed, null);
      double adverse = sign > 0 ? bar.low().doubleValue() : bar.high().doubleValue();
      double favorable = sign > 0 ? bar.high().doubleValue() : bar.low().doubleValue();
      boolean stop = (adverse - plan.stop()) * sign <= 0;
      boolean target = (favorable - plan.target1()) * sign >= 0;
      boolean touch = (adverse - trigger) * sign <= 0 && (favorable - trigger) * sign >= 0;
      double price = bar.close().doubleValue();
      if (stop || target) {
        String state =
            (stop && target) || (target && touch)
                ? "AMBIGUOUS"
                : stop ? "STOP_SEEN" : "TARGET_SEEN";
        return new ShadowRetest(state, observed, price);
      }
      double extension = (price - trigger) * sign;
      if (touch && extension >= 0 && extension <= reward / 3 && observed.isBefore(plan.expiresAt()))
        return new ShadowRetest("RETEST", observed, price);
    }
    if (now.isBefore(plan.expiresAt())) return new ShadowRetest("PENDING", now, null);
    return new ShadowRetest(
        start.isBefore(limit) ? "NO_CONFIRMED_RETEST" : "NO_FULL_MINUTE", end, null);
  }
}
