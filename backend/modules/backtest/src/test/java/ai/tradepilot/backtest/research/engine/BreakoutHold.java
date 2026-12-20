package ai.tradepilot.backtest.research.engine;

import java.util.Optional;

/** Wait for the next close beyond the original breakout level. */
final class BreakoutHold {
  private int pairs, skips, delayed, missing, cut;
  private double original, alternative, retainedOriginal;

  void add(SimulatedTrade t, EntryDelayStudy sim, double edge) {
    var b = sim.bars();
    int i = b.indexAtOrAfter(t.entryTime());
    boolean sustained = t.direction() * (b.close(i) - edge) > 0;
    Optional<SimulatedTrade> next =
        sustained ? sim.replay(t.entryTime() + 300, t.direction()) : Optional.empty();
    score(t.r(), sustained, next);
  }

  void score(double base, boolean sustained, Optional<SimulatedTrade> next) {
    if (!sustained) skips++;
    else if (next.isEmpty()) {
      missing++;
      return;
    } else if (next.get().reason() == SimulatedTrade.Exit.END_OF_DATA) {
      cut++;
      return;
    } else {
      delayed++;
      retainedOriginal += base;
      alternative += next.get().r();
    }
    pairs++;
    original += base;
  }

  String csv() {
    return pairs
        + ","
        + skips
        + ","
        + delayed
        + ","
        + missing
        + ","
        + cut
        + ","
        + ContextPaths.mean(original, pairs)
        + ","
        + ContextPaths.mean(alternative, pairs)
        + ","
        + ContextPaths.mean(alternative, delayed)
        + ","
        + ContextPaths.mean(retainedOriginal, delayed)
        + ","
        + ContextPaths.mean(original - retainedOriginal, skips);
  }
}
