package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Result;
import ai.tradepilot.backtest.forward.ForwardReport.Observation;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Rolling diagnostics only. No holdout or strategy selection authority. */
public record RollingReview(
    long start,
    long split,
    long end,
    int expected,
    int priorResolved,
    int recentResolved,
    List<Comparison> comparisons) {
  public record Period(int samples, int wins, Double mean, Double stressed) {}

  public record Comparison(String role, String regime, Period prior, Period recent, String state) {}

  private record Key(String role, String regime) implements Comparable<Key> {
    public int compareTo(Key other) {
      int cmp = role.compareTo(other.role);
      return cmp == 0 ? regime.compareTo(other.regime) : cmp;
    }
  }

  private static final class Stats {
    int n, wins;
    double sum, stress;

    void add(Result r) {
      n++;
      if (r.net() > 0) wins++;
      sum += r.net();
      stress += r.stressed();
    }

    Period finish() {
      return new Period(n, wins, ForwardReport.mean(sum, n), ForwardReport.mean(stress, n));
    }
  }

  private static final class Pair {
    Stats[] halves = {new Stats(), new Stats()};

    Comparison compare(Key k) {
      Period a = halves[0].finish(), b = halves[1].finish();
      String state =
          Math.min(a.samples(), b.samples()) < 30
              ? "SPARSE"
              : b.mean() < a.mean() ? "DECLINING" : "NO_DECLINE";
      return new Comparison(k.role(), k.regime(), a, b, state);
    }
  }

  private static void add(
      Map<Key, Pair> map, int index, String role, String regime, Result result) {
    if (result == null) return;
    for (String group : List.of("", regime)) {
      map.computeIfAbsent(new Key(role, group), k -> new Pair()).halves[index].add(result);
      if (regime.isEmpty()) break;
    }
  }

  static RollingReview calculate(List<Observation> rows, long now, int days) {
    // Leave an hour for resolution and an hour between the two entry cohorts.
    long end = now - now % 300 - 3600;
    int expected = (days * 288 - 25) / 2;
    long split = end - expected * 300L;
    long start = split - 3600 - expected * 300L;
    int[] resolved = {0, 0};
    Map<Key, Pair> map = new TreeMap<>();
    for (var row : rows) {
      var f = row.forecast();
      var o = row.outcome();
      long t = f.entry();
      if (t < start
          || t >= end
          || (t < split && t >= split - 3600)
          || o == null
          || o.gap()
          || f.version() != 1) continue;
      int i = t < split ? 0 : 1;
      resolved[i]++;
      String regime = f.regime();
      add(map, i, "Technical", regime, o.technical());
      add(map, i, "Breakout", regime, o.breakout());
      add(map, i, "Advisory", regime, o.advisory());
      if (o.ai() != null) {
        add(map, i, "AI", regime, o.ai());
        add(map, i, "Paired technical", regime, o.technical());
        add(map, i, "Veto", regime, o.veto());
        if (o.ai().side() != 0) add(map, i, "Directional AI", regime, o.ai());
      }
      if (f.sweep() != 0) {
        Double room = f.sweep() > 0 ? f.up() : f.down();
        String quality =
            room == null
                ? "Unrated"
                : room >= f.target() + f.friction() ? "Qualified" : "Below target";
        add(map, i, quality, regime, o.technical());
        add(
            map,
            i,
            f.ai() == null
                ? "Absent"
                : f.ai() == 0 ? "Declined" : f.ai() == f.sweep() ? "Agreed" : "Opposed",
            regime,
            o.technical());
        if (o.recheck() != null && "ALIGNED".equals(o.recheck().state())) {
          add(map, i, "Delayed", regime, o.recheck().result());
          add(map, i, "Matched immediate", regime, o.technical());
        }
      }
    }
    return new RollingReview(
        start,
        split,
        end,
        expected,
        resolved[0],
        resolved[1],
        map.entrySet().stream().map(e -> e.getValue().compare(e.getKey())).toList());
  }
}
