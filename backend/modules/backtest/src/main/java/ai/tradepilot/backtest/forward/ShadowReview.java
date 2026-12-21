package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardReport.Curve;
import ai.tradepilot.backtest.forward.ForwardReport.Observation;
import java.util.*;

public record ShadowReview(
    int version,
    List<ShadowSelection> queue,
    List<Trace> recent,
    int legacy,
    int pending,
    int gaps,
    int missedSlots,
    List<Trial> trials,
    Paper paper,
    String recommendation) {
  public record Trace(
      ShadowSelection selection, String state, Double baseline, Double net, Double stressed) {}

  public record Paper(
      int eligible, int matched, Double baselineR, Double filteredR, Double stressedFilteredR) {}

  public record Trial(
      String period,
      int pairs,
      int changes,
      int fills,
      double champion,
      double challenger,
      double stressedChampion,
      double stressedChallenger,
      double baseDrawdown,
      double drawdown,
      String status,
      SelectionAttribution attribution) {}

  record Input(Observation row, ShadowSelection selection) {}

  private static class Pair {
    final Curve base = new Curve(), shadow = new Curve();
    final SelectionAttribution.Builder attribution = new SelectionAttribution.Builder();
    int n;

    Trial finish(String name, int pairs, int changes) {
      String state =
          n < pairs || shadow.changes < changes
              ? "COLLECT"
              : shadow.net <= Math.max(0, base.net) || shadow.stress <= Math.max(0, base.stress)
                  ? "NET_SHORTFALL"
                  : shadow.drawdown > base.drawdown ? "DRAWDOWN" : "SCREENED";
      return new Trial(
          name,
          n,
          shadow.changes,
          shadow.fills,
          base.net,
          shadow.net,
          base.stress,
          shadow.stress,
          base.drawdown,
          shadow.drawdown,
          state,
          attribution.finish());
    }
  }

  static ShadowReview build(
      List<Input> rows, RollingReview window, long now, int minPairs, int minChanges, Paper paper) {
    List<ShadowSelection> queue = new ArrayList<>();
    Deque<Trace> traces = new ArrayDeque<>();
    Pair[] tests = {new Pair(), new Pair(), new Pair(), new Pair()};
    int legacy = 0, pending = 0, gaps = 0;
    for (var x : rows) {
      var pick = x.selection();
      long t = x.row().forecast().entry();
      if (pick == null || pick.version() != 1 || pick.entry() != t) {
        legacy++;
        continue;
      }
      var o = x.row().outcome();
      if (o == null) {
        pending++;
        if (t > now || pick.expires() > now) queue.add(pick);
      }
      if (!pick.ranked().isEmpty() || pick.choice().equals("WATCH")) {
        var result = o == null || o.gap() ? null : pick.score(o);
        String state =
            o == null
                ? "PENDING"
                : result == null
                    ? "GAP"
                    : switch (pick.choice()) {
                      case "WATCH" ->
                          Boolean.TRUE.equals(o.watchConfirmed()) ? "CONFIRMED" : "EXPIRED";
                      case "RECHECK" -> o.recheck().state();
                      default -> result.side() == 0 ? "FLAT" : "SCORED";
                    };
        traces.addFirst(
            new Trace(
                pick,
                state,
                result == null ? null : o.technical().net(),
                result == null ? null : result.net(),
                result == null ? null : result.stressed()));
        if (traces.size() > 12) traces.removeLast();
      }
      if (t < window.start()
          || t >= window.end()
          || (t < window.split() && t >= window.split() - 3600)) continue;
      if (o == null || o.gap() || pick.score(o) == null) {
        gaps++;
        continue;
      }
      int index = t < window.split() ? 0 : 1;
      long origin = index == 0 ? window.start() : window.split();
      for (int k = index; k < 4; k += 2) {
        if (k >= 2 && (t - origin) % 3600 != 0) continue;
        Pair pair = tests[k];
        pair.n++;
        pair.base.add(o.technical(), o.technical());
        var selected = pick.score(o);
        pair.shadow.add(selected, o.technical());
        pair.attribution.add(pick, o, selected);
      }
    }
    Collections.reverse(queue);
    String[] labels = {"Prior", "Recent", "Prior hourly", "Recent hourly"};
    List<Trial> trials = new ArrayList<>();
    for (int i = 0; i < 4; i++) trials.add(tests[i].finish(labels[i], minPairs, minChanges));
    int missed = 2 * window.expected() - tests[0].n - tests[1].n - gaps;
    String verdict =
        missed != 0 || gaps != 0
            ? "RESTORE_COVERAGE"
            : trials.stream().anyMatch(t -> t.status().equals("COLLECT"))
                ? "COLLECT"
                : trials.stream().anyMatch(t -> !t.status().equals("SCREENED"))
                    ? "RETAIN_CHAMPION"
                    : tests[1].shadow.net / tests[1].n < tests[0].shadow.net / tests[0].n
                        ? "CHECK_DRIFT"
                        : paper.matched() < minChanges
                            ? "COLLECT_PAPER"
                            : paper.filteredR() <= Math.max(0, paper.baselineR())
                                    || paper.stressedFilteredR() <= 0
                                ? "RETAIN_CHAMPION"
                                : "REQUEST_SEALED_STUDY";
    return new ShadowReview(
        1,
        List.copyOf(queue),
        List.copyOf(traces),
        legacy,
        pending,
        gaps,
        missed,
        List.copyOf(trials),
        paper,
        verdict);
  }
}
