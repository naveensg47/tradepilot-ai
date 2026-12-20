package ai.tradepilot.backtest.research.engine;

import ai.tradepilot.backtest.forward.MarketFeatures;
import java.util.Locale;

/** ADR 0103. Only original trade outcomes contribute to the comparison. */
final class EntryFeasibility {
  private EntryFeasibility() {}

  static boolean selected(double room, double opposing, double target, double friction) {
    return room >= target + friction && room >= opposing + friction;
  }

  static boolean viable(
      int side, double close, double adverse, double fill, ExitPlan plan, double friction) {
    double extension = side * (fill - close);
    double risk = plan.stopPoints() + extension;
    double reward = plan.targetPoints() - extension;
    return side * (fill - adverse) > 0
        && risk > 0
        && reward > 0
        && reward - friction >= risk + friction;
  }

  static final class Cell {
    int kept, dropped, winners, losers;
    double accepted, rejected;

    void add(boolean keep, double r) {
      if (keep) {
        kept++;
        accepted += r;
      } else {
        dropped++;
        rejected += r;
        if (r > 0) winners++;
        if (r < 0) losers++;
      }
    }

    private String avg(double sum, int n) {
      return n == 0 ? "" : String.format(Locale.ROOT, "%.8f", sum / n);
    }

    boolean passes() {
      return kept >= 30
          && dropped >= 30
          && accepted > 0
          && accepted / kept > rejected / dropped
          && rejected < 0;
    }

    String csv() {
      return String.join(
          ",",
          Integer.toString(kept),
          Integer.toString(dropped),
          Integer.toString(winners),
          Integer.toString(losers),
          avg(accepted, kept),
          avg(rejected, dropped),
          avg(accepted, kept + dropped),
          avg(accepted + rejected, kept + dropped),
          passes() ? "REVIEW" : "HOLD");
    }
  }

  static void report(String key, PairedReplay.Window window, byte[] signals, EntryDelayStudy sim) {
    var b = sim.bars();
    var costs = sim.costs();
    var plan = sim.exit();
    var cells = new Cell[] {new Cell(), new Cell(), new Cell(), new Cell()};
    int cut = 0;
    for (int i = b.indexAtOrAfter(window.start().getEpochSecond()) - 1;
        i < signals.length - 1;
        i++) {
      int d = signals[i];
      if (d == 0) continue;
      double friction = 2 * (costs.marketFillCost() + costs.fee(b.close(i), false));
      boolean select =
          selected(
              MarketFeatures.movement(b, i + 1, d),
              MarketFeatures.movement(b, i + 1, -d),
              plan.targetPoints(),
              friction);
      boolean enter =
          viable(
              d,
              b.close(i),
              d > 0 ? b.low(i) : b.high(i),
              b.open(i + 1) + d * costs.marketFillCost(),
              plan,
              friction);
      var trade = sim.replay(b.openTime(i + 1), d);
      if (trade.isEmpty() || trade.get().reason() == SimulatedTrade.Exit.END_OF_DATA) {
        cut++;
        continue;
      }
      double r = trade.get().r();
      cells[0].add(true, r);
      cells[1].add(select, r);
      cells[2].add(enter, r);
      cells[3].add(select && enter, r);
    }
    var names = new String[] {"ALL", "ROOM", "ENTRY", "BOTH"};
    for (int j = 0; j < cells.length; j++)
      System.out.println("FEASIBILITY," + key + "," + names[j] + "," + cut + "," + cells[j].csv());
  }
}
