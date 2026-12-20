package ai.tradepilot.backtest.forward;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.FundingRates;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.strategy.SetupFamily;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Pure five-minute forecasts. No order, model, or account dependencies. */
public final class ForwardModel {
  private ForwardModel() {}

  public record Advice(double stop, double target, Double trigger, Double anchor, long expires) {}

  public record Read(
      Long id, String regime, String decision, Integer ai, Advice direct, Integer conviction) {
    public Read(Long id, String regime, String decision, Integer ai, Advice direct) {
      this(id, regime, decision, ai, direct, null);
    }
  }

  public record Snapshot(
      int version,
      long entry,
      String session,
      String regime,
      String decision,
      Integer ai,
      int sweep,
      int breakout,
      int watch,
      double high,
      double low,
      double edge,
      boolean fragile,
      Double up,
      Double down,
      double friction,
      double target,
      double atr,
      Advice advice,
      Integer conviction) {}

  public record Result(int side, double net, double stressed) {}

  public record Outcome(
      boolean gap,
      Boolean failed,
      boolean usedAdvice,
      Result technical,
      Result ai,
      Result veto,
      Result advisory,
      Result breakout,
      Boolean watchConfirmed,
      Recheck recheck) {}

  public record Recheck(String state, int slots, Result result) {}

  static CostModel costs(String symbol) {
    boolean gold = symbol.equals("XAUTUSD");
    double tick = gold ? .01 : .5;
    return new CostModel(
        gold ? .0001 : .0002,
        gold ? .0001 : .0005,
        .18,
        tick,
        gold ? .1 : 1,
        .05,
        tick,
        FundingRates.flat(.0001, 28800));
  }

  static boolean complete(List<Candle> bars, Instant start, int n) {
    if (bars.size() != n) return false;
    for (int i = 0; i < n; i++)
      if (!bars.get(i).openTime().equals(start.plusSeconds(i * 300L))) return false;
    return true;
  }

  static Snapshot predict(
      String symbol, Instant entry, List<Candle> history, Read read, Advice armed) {
    int n = history.size();
    if (n < 21 || !complete(history, entry.minusSeconds((n + 1) * 300L), n))
      throw new IllegalArgumentException("Incomplete history");
    Bars b = Bars.of(symbol, Timeframe.M5, history);
    var indicators = new IndicatorCache(b);
    int i = n - 1;
    int sweep =
        SetupRules.signals(SetupFamily.SWEEP_RECLAIM, Map.of("lookback", 20), indicators)[i];
    int breakout =
        SetupRules.signals(SetupFamily.BREAKOUT, Map.of("lookback", 20, "trend", 50), indicators)[
            i];
    double hi = indicators.highestBefore(20)[i], lo = indicators.lowestBefore(20)[i];
    double edge = breakout == 1 ? hi : lo;
    boolean fragile = breakout != 0 && breakout * (b.close(i) - edge) < (b.high(i) - b.low(i)) / 4;
    double high = b.high(i), low = b.low(i);
    for (int j = i - 19; j < i; j++) {
      high = Math.max(high, b.high(j));
      low = Math.min(low, b.low(j));
    }
    double tenth = (high - low) / 10;
    int watch =
        tenth == 0 ? 0 : b.close(i) <= low + tenth ? 1 : b.close(i) >= high - tenth ? -1 : 0;
    var c = costs(symbol);
    double friction = 2 * (c.marketFillCost() + c.fee(b.close(i), false));
    Advice advice =
        sweep == 0
            ? null
            : armed != null
                ? armed
                : read.ai() != null && read.ai() == sweep ? read.direct() : null;
    double atr = indicators.atr()[i];
    return new Snapshot(
        1,
        entry.getEpochSecond(),
        MarketFeatures.session(entry),
        read.regime(),
        read.decision(),
        read.ai(),
        sweep,
        breakout,
        watch,
        high,
        low,
        edge,
        fragile,
        n >= 288 ? MarketFeatures.movement(b, n, 1) : null,
        n >= 288 ? MarketFeatures.movement(b, n, -1) : null,
        friction,
        symbol.equals("XAUTUSD") ? 10 : 200,
        Double.isFinite(atr) ? atr : 0,
        advice,
        read.ai() != null && read.ai() != 0 ? read.conviction() : null);
  }

  static Outcome score(String symbol, Snapshot s, List<Candle> path) {
    return score(symbol, s, path, List.of());
  }

  static Outcome score(String symbol, Snapshot s, List<Candle> path, List<Snapshot> later) {
    if (!complete(path, Instant.ofEpochSecond(s.entry() - 300), 13))
      return new Outcome(true, null, false, null, null, null, null, null, null, null);
    var next = path.getFirst();
    double close = next.close().doubleValue(), open = next.open().doubleValue();
    Boolean confirmed =
        s.watch() == 0
            ? null
            : s.watch() == 1
                ? next.low().doubleValue() < s.low() && close > s.low() && close > open
                : next.high().doubleValue() > s.high() && close < s.high() && close < open;
    Bars b = Bars.of(symbol, Timeframe.M5, path.subList(1, 13));
    CostModel c = costs(symbol);
    Result tech = trade(b, s, s.sweep(), null, c);
    Integer ai = s.ai();
    return new Outcome(
        false,
        s.breakout() == 0 ? null : s.breakout() * (close - s.edge()) <= 0,
        s.advice() != null,
        tech,
        ai == null ? null : trade(b, s, ai, null, c),
        ai == null ? null : ai == s.sweep() ? tech : flat(),
        s.advice() == null ? tech : trade(b, s, s.sweep(), s.advice(), c),
        trade(b, s, s.breakout(), null, c),
        confirmed,
        ai != null && ai == 0 && s.sweep() != 0 ? reassess(s, b, c, next, later) : null);
  }

  static Recheck reassess(Snapshot s, Bars b, CostModel c, Candle pending, List<Snapshot> later) {
    int d = s.sweep();
    double wick = d > 0 ? s.low() : s.high();
    if (d * ((d > 0 ? pending.low() : pending.high()).doubleValue() - wick) <= 0)
      return new Recheck("INVALIDATED", 0, flat());
    int declines = 0;
    for (int i = 1; i <= 3; i++) {
      double adverse = d > 0 ? b.low(i - 1) : b.high(i - 1);
      double favorable = d > 0 ? b.high(i - 1) : b.low(i - 1);
      double open = b.open(i);
      if (d * (adverse - wick) <= 0 || d * (open - wick) <= 0)
        return new Recheck("INVALIDATED", i, flat());
      if (d * (favorable - b.open(0)) >= s.target() || d * (open - b.open(0)) >= s.target())
        return new Recheck("SPENT", i, flat());
      if (later.size() < i || later.get(i - 1).entry() != s.entry() + i * 300L)
        return new Recheck("GAP", i, null);
      Integer ai = later.get(i - 1).ai();
      if (ai == null) continue;
      if (ai == 0) {
        declines++;
        continue;
      }
      if (ai != d) return new Recheck("OPPOSED", i, flat());
      return new Recheck(
          "ALIGNED",
          i,
          new Result(d, net(b, s, d, null, c, i), net(b, s, d, null, c.stressed(1.5), i)));
    }
    return new Recheck(
        declines == 3 ? "DECLINED" : declines == 0 ? "UNREAD" : "PARTIAL", 3, flat());
  }

  private static Result flat() {
    return new Result(0, 0, 0);
  }

  static Result trade(Bars b, Snapshot s, int d, Advice a, CostModel c) {
    if (d == 0) return flat();
    int first = 0;
    if (a != null && a.trigger() != null) {
      if (a.anchor() == null || a.trigger().equals(a.anchor())) return flat();
      for (; first < 11; first++) {
        if (b.closeTime(first) >= a.expires()
            || !inside(d, a, b.low(first))
            || !inside(d, a, b.high(first))) return flat();
        if ((b.close(first) - a.trigger()) * (a.trigger() - a.anchor()) >= 0) break;
      }
      if (first == 11) return flat();
      first++;
    }
    if (a != null && !inside(d, a, b.open(first))) return flat();
    return new Result(d, net(b, s, d, a, c, first), net(b, s, d, a, c.stressed(1.5), first));
  }

  private static boolean inside(int d, Advice a, double p) {
    return d * (p - a.stop()) > 0 && d * (a.target() - p) > 0;
  }

  private static double net(Bars b, Snapshot s, int d, Advice a, CostModel c, int first) {
    double entry = b.open(first) + d * c.marketFillCost();
    double exit = b.close(11) - d * c.marketFillCost();
    long time = b.closeTime(11);
    boolean maker = false;
    if (a != null)
      for (int i = first; i < 12; i++) {
        double adverse = d > 0 ? b.low(i) : b.high(i);
        double favorable = d > 0 ? b.high(i) : b.low(i);
        if (d * (adverse - a.stop()) <= 0) {
          double trigger = d * (b.open(i) - a.stop()) < 0 ? b.open(i) : a.stop();
          exit = trigger - d * (c.marketFillCost() + s.atr() * c.stopSlipAtr());
          time = b.closeTime(i);
          break;
        }
        if (d * (favorable - a.target()) >= c.targetThroughPoints()) {
          maker = true;
          exit = a.target();
          time = b.closeTime(i);
          break;
        }
      }
    return d * (exit - entry)
        - c.fee(entry, false)
        - c.fee(exit, maker)
        - c.funding().paid(d, b.openTime(first), time, entry);
  }
}
