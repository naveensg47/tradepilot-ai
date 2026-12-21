package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Result;
import ai.tradepilot.backtest.forward.ForwardReport.Curve;
import java.time.Instant;
import java.util.*;

/** Read-only chronological replay of a regime-specific abstention. Never a live policy. */
public record AdaptiveReview(
    long cutoff,
    int prior,
    int expectedPrior,
    int expectedRecent,
    Supply supply,
    List<Rule> rules,
    Trial recent,
    Trial hourly,
    Paper paper,
    List<String> blockers) {

  public record Supply(
      int picks,
      int directional,
      int watched,
      int candidates,
      int thin,
      int floor,
      int maximum,
      Map<String, Integer> reasons) {}

  // Supply is descriptive across the entire loaded period, including pending outcomes.
  // Keep it separate from all training and scoring.
  static Supply supply(List<Entry> entries) {
    int picks = 0, directional = 0, watched = 0, candidates = 0, thin = 0, maximum = 0;
    var reasons = new TreeMap<String, Integer>();
    for (var entry : entries) {
      var pick = entry.input().selection();
      if (pick == null || pick.entry() != entry.at() || pick.version() != 1) continue;
      picks++;
      if (pick.choice().equals("WATCH")) watched++;
      if (Set.of("SWEEP", "BREAKOUT", "RECHECK").contains(pick.choice())) directional++;
      for (var option : pick.ranked()) {
        candidates++;
        maximum = Math.max(maximum, option.samples());
        if (option.samples() < ShadowSelection.MIN_HISTORY) thin++;
        reasons.merge(option.reason(), 1, Integer::sum);
      }
    }
    return new Supply(
        picks,
        directional,
        watched,
        candidates,
        thin,
        ShadowSelection.MIN_HISTORY,
        maximum,
        Collections.unmodifiableMap(reasons));
  }

  public record Rule(
      String regime,
      String route,
      int fills,
      double net,
      double stress,
      boolean pause,
      int laterFills,
      double laterNet,
      double laterStress) {}

  public record Trial(
      int pairs,
      int changed,
      double original,
      double filtered,
      double stressedOriginal,
      double stressedFiltered,
      double originalDrawdown,
      double filteredDrawdown,
      double originalStressDrawdown,
      double filteredStressDrawdown) {}

  public record Paper(
      int matched,
      int retained,
      Double originalR,
      Double filteredR,
      Double originalStressR,
      Double filteredStressR) {}

  record Entry(long at, Instant resolved, ShadowReview.Input input) {}

  record Signal(long at, double net, double stress) {}

  private record Key(String regime, String role) {}

  private static final Result FLAT = new Result(0, 0, 0);

  private static class History {
    final Curve prior = new Curve(), later = new Curve();

    boolean pause(int floor) {
      return prior.fills >= floor && prior.net < 0 && prior.stress < 0;
    }
  }

  private static class Comparison {
    int n;
    final Curve base = new Curve(), filtered = new Curve();

    void add(Result result, boolean pause) {
      n++;
      base.add(result, result);
      filtered.add(pause ? FLAT : result, result);
    }

    Trial finish() {
      return new Trial(
          n,
          filtered.changes,
          base.net,
          filtered.net,
          base.stress,
          filtered.stress,
          base.drawdown,
          filtered.drawdown,
          base.stressDrawdown,
          filtered.stressDrawdown);
    }

    boolean passes(int pairs, int changes) {
      return n >= pairs
          && filtered.changes >= changes
          && filtered.net > Math.max(0, base.net)
          && filtered.stress > Math.max(0, base.stress)
          && filtered.drawdown <= base.drawdown
          && filtered.stressDrawdown <= base.stressDrawdown;
    }
  }

  static AdaptiveReview build(
      List<Entry> entries,
      List<Signal> signals,
      RollingReview w,
      Instant now,
      int pairs,
      int changes,
      ForwardReport.Health health) {
    // The first recent pick may be captured five minutes before its entry. Reserve one extra
    // training slot for resolution beyond the usual one-hour embargo.
    long cutoff = w.split() - 300;
    int expectedPrior = w.expected() - 1, prior = 0;
    var histories = new LinkedHashMap<Key, History>();
    var full = new Comparison();
    var hourly = new Comparison();
    var immediate = new HashMap<Long, Boolean>();
    var blockers = new LinkedHashSet<String>();
    long previous = Long.MIN_VALUE;
    Double target = null;
    for (var entry : entries) {
      long t = entry.at();
      boolean training = t < cutoff - 3600;
      if (t < w.start() || t >= w.end() || (!training && t < w.split())) continue;
      if (t <= previous || t % 300 != 0) {
        blockers.add("Invalid capture grid");
        continue;
      }
      previous = t;
      var f = entry.input().row().forecast();
      var pick = entry.input().selection();
      var o = entry.input().row().outcome();
      if (pick == null
          || pick.version() != 1
          || f.version() != 1
          || pick.entry() != t
          || f.entry() != t
          || !Objects.equals(f.regime(), pick.regime())
          || f.target() != pick.target()
          || o == null
          || o.gap()
          || entry.resolved() == null
          || entry.resolved().isAfter(training ? Instant.ofEpochSecond(cutoff) : now)) continue;
      if (target == null) target = f.target();
      if (target != f.target()) blockers.add("Target changed");
      var r = pick.score(o);
      if (r == null) continue;
      var history =
          histories.computeIfAbsent(new Key(f.regime(), pick.choice()), k -> new History());
      if (training) {
        prior++;
        history.prior.add(r, r);
        continue;
      }
      history.later.add(r, r);
      boolean pause = history.pause(changes);
      full.add(r, pause);
      if ((t - w.split()) % 3600 == 0) hourly.add(r, pause);
      if (Set.of("SWEEP", "BREAKOUT").contains(pick.choice()) && r.side() != 0)
        immediate.put(t, !pause);
    }
    List<Rule> rules = new ArrayList<>();
    histories.forEach((k, h) -> {
      if (h.prior.fills + h.later.fills > 0)
        rules.add(
            new Rule(
                k.regime(),
                k.role(),
                h.prior.fills,
                h.prior.net,
                h.prior.stress,
                h.pause(changes),
                h.later.fills,
                h.later.net,
                h.later.stress));
    });
    var paper = new Comparison();
    for (var s : signals) {
      Boolean keep = immediate.get(s.at());
      if (keep != null) paper.add(new Result(1, s.net(), s.stress()), !keep);
    }
    if (prior != expectedPrior || full.n != w.expected())
      blockers.add("Incomplete or late evidence");
    if (health.overdue() > 0
        || health.lastCapture() == null
        || now.getEpochSecond() - health.lastCapture() > 600)
      blockers.add("Capture or resolution overdue");
    if (!full.passes(pairs, changes)) blockers.add("Recent comparison");
    if (!hourly.passes(pairs, changes)) blockers.add("Hourly comparison");
    if (paper.filtered.fills < changes || !paper.passes(pairs, changes))
      blockers.add("Private paper comparison");
    int n = paper.n;
    return new AdaptiveReview(
        cutoff,
        prior,
        expectedPrior,
        w.expected(),
        supply(entries),
        List.copyOf(rules),
        full.finish(),
        hourly.finish(),
        new Paper(
            n,
            paper.filtered.fills,
            ForwardReport.mean(paper.base.net, n),
            ForwardReport.mean(paper.filtered.net, n),
            ForwardReport.mean(paper.base.stress, n),
            ForwardReport.mean(paper.filtered.stress, n)),
        List.copyOf(blockers));
  }
}
