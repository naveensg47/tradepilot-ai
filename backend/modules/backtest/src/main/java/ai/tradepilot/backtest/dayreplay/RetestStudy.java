package ai.tradepilot.backtest.dayreplay;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.ExitPlan;
import ai.tradepilot.backtest.research.engine.FastSimulator;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.strategy.PlaybookRegime;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Offline paired study of the recorded skip versus a single next-open retest. No execution port.
 */
public final class RetestStudy {
  private RetestStudy() {}

  /** A frozen research rule. Limits must come from the study manifest, never live defaults. */
  public record Rule(
      String version,
      String symbol,
      Direction direction,
      PlaybookRegime slot,
      int stableBars,
      double targetPoints,
      double minNetR,
      int holdBars) {
    public Rule {
      if (version == null
          || version.isBlank()
          || symbol == null
          || direction == null
          || slot == null
          || stableBars < 1
          || holdBars < 1
          || !Double.isFinite(targetPoints)
          || targetPoints <= 0
          || !Double.isFinite(minNetR)
          || minNetR < 0) throw new IllegalArgumentException("Invalid study rule");
    }
  }

  /** External point-in-time evidence of risk capacity and absence of conflicting exposure. */
  public record Clearance(long planId, Instant at, boolean permitted, double maxLossPoints) {}

  /** Baseline is the recorded chase veto with no entry. Missing outcomes remain unscored. */
  public record Pair(
      long planId, String baseline, String decision, String version, SimulatedTrade trade) {}

  /** Evaluate one isolated plan. The observation window ends at the supplied historical cutoff. */
  public static Pair compare(
      DayPlan plan,
      List<Candle> history,
      Instant cutoff,
      List<Rule> frozen,
      RegimeLabeller labeller,
      Clearance clearance,
      CostModel costs,
      TradingRules rules) {
    ShadowRetest evidence = ShadowRetest.inspect(plan, history, cutoff);
    if (evidence == null) return new Pair(plan.id(), "UNVERIFIED", "INELIGIBLE", null, null);
    if (!"RETEST".equals(evidence.state())) return skip(plan, evidence.state());
    Instant at = evidence.observedAt();
    if (clearance == null
        || clearance.planId() != plan.id()
        || !at.equals(clearance.at())
        || !clearance.permitted()
        || !Double.isFinite(clearance.maxLossPoints())
        || clearance.maxLossPoints() <= 0) return skip(plan, "RISK_UNVERIFIED_OR_BLOCKED");
    List<Candle> bars =
        history.stream()
            .filter(c ->
                c.symbol().equals(plan.symbol())
                    && c.timeframe() == Timeframe.M1
                    && !c.closeTime().isAfter(cutoff))
            .sorted(Comparator.comparing(Candle::openTime))
            .toList();
    int split = 0;
    while (split < bars.size() && !bars.get(split).closeTime().isAfter(at)) split++;
    List<Candle> prefix = bars.subList(0, split);
    if (prefix.isEmpty() || !continuous(prefix)) return skip(plan, "DATA_GAP");
    byte[] labels = labeller.label(Timeframe.M1, prefix);
    if (labels.length != split) return skip(plan, "NO_REGIME");
    byte label = labels[split - 1];
    int sign = plan.direction().sign();
    int trend = RegimeLabels.trendDirection(label);
    if (RegimeLabels.slot(label) == null || trend != 0 && trend != sign)
      return skip(plan, "REGIME_BLOCK");
    int stable = 1;
    while (stable < split && labels[split - stable - 1] == label) stable++;
    Rule selected = null;
    for (Rule r : frozen) {
      if (!r.symbol().equals(plan.symbol())
          || r.direction() != plan.direction()
          || r.slot() != RegimeLabels.slot(label)
          || stable < r.stableBars()) continue;
      if (selected != null) return skip(plan, "CONFLICT");
      selected = r;
    }
    if (selected == null) return skip(plan, "NO_STABLE_RULE");
    if (split >= bars.size() || !bars.get(split).openTime().equals(at))
      return skip(plan, "NO_NEXT_OPEN");
    double entry = bars.get(split).open().doubleValue() + sign * costs.marketFillCost();
    double extension = (entry - plan.trigger()) * sign;
    double room = (plan.target1() - plan.trigger()) * sign;
    if (extension < 0 || extension > room / 3) return skip(plan, "GAP_OR_CHASE");
    double risk = (entry - plan.stop()) * sign;
    double reward = selected.targetPoints();
    if (reward > room - extension) return skip(plan, "TARGET_BEYOND_THESIS");
    double slip = costs.marketFillCost() + costs.stopSlipAtr() * plan.atr();
    double loss =
        risk + slip + costs.fee(entry, false) + costs.fee(plan.stop() - sign * slip, false);
    double gain = reward - costs.fee(entry, false) - costs.fee(entry + sign * reward, true);
    if (!(risk > 0 && plan.atr() >= 0 && loss > 0 && loss <= clearance.maxLossPoints()))
      return skip(plan, "RISK_LIMIT");
    if (!(gain > 0 && gain / loss >= selected.minNetR())) return skip(plan, "NET_REWARD");
    // Stop at the first gap. Never let a later gap erase an already resolved outcome.
    int end = split + 1;
    while (end < bars.size()
        && end - split < selected.holdBars()
        && bars.get(end).openTime().equals(bars.get(end - 1).closeTime())) end++;
    List<Candle> sample = bars.subList(split - 1, end);
    if (end < bars.size() && bars.get(end).openTime().isBefore(bars.get(end - 1).closeTime()))
      return skip(plan, "DATA_GAP");
    byte[] signals = new byte[sample.size()];
    signals[0] = (byte) sign;
    double[] atr = new double[sample.size()];
    Arrays.fill(atr, plan.atr());
    var trades =
        FastSimulator.run(
            Bars.of(plan.symbol(), Timeframe.M1, sample),
            signals,
            new ExitPlan[] {new ExitPlan(risk, reward, 0, selected.holdBars())},
            costs,
            rules,
            0,
            atr);
    if (trades.isEmpty()) return skip(plan, "SESSION_BLOCK");
    SimulatedTrade trade = trades.getFirst();
    if (trade.reason() == SimulatedTrade.Exit.END_OF_DATA) return skip(plan, "UNRESOLVED");
    return new Pair(plan.id(), "CHASED", "SIMULATED", selected.version(), trade);
  }

  private static boolean continuous(List<Candle> bars) {
    for (int i = 1; i < bars.size(); i++)
      if (!bars.get(i - 1).closeTime().equals(bars.get(i).openTime())) return false;
    return true;
  }

  private static Pair skip(DayPlan plan, String reason) {
    return new Pair(plan.id(), "CHASED", reason, null, null);
  }
}
