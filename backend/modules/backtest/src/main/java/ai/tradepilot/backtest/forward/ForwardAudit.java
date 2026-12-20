package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardReport.Observation;
import java.util.List;
import java.util.TreeMap;

/** Read-only diagnostics. Missing slots cannot be assigned to a session or regime. */
public record ForwardAudit(
    Long lastEntry,
    Long missingSlots,
    int overdue,
    int absent,
    int declines,
    int directional,
    List<Comparison> comparisons) {
  public record Comparison(
      String kind,
      int count,
      int profitableTechnical,
      int losingTechnical,
      Double technicalMean,
      Double aiMean,
      Double delta,
      Double stressedDelta) {}

  private static class Sample {
    int n, wins, losses;
    double technical, ai, stress;

    void add(ForwardModel.Outcome o) {
      n++;
      double t = o.technical().net();
      if (t > 0) wins++;
      if (t < 0) losses++;
      technical += t;
      ai += o.ai().net();
      stress += o.ai().stressed() - o.technical().stressed();
    }

    Comparison result(String kind) {
      return new Comparison(
          kind, n, wins, losses, technical / n, ai / n, (ai - technical) / n, stress / n);
    }
  }

  static ForwardAudit summarize(List<Observation> rows, long now, boolean overall) {
    long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
    int absent = 0, declines = 0, directional = 0, overdue = 0;
    var samples = new TreeMap<String, Sample>();
    for (var row : rows) {
      var f = row.forecast();
      first = Math.min(first, f.entry());
      last = Math.max(last, f.entry());
      if (f.ai() == null) absent++;
      else if (f.ai() == 0) declines++;
      else directional++;
      var o = row.outcome();
      if (o == null) {
        if (now >= f.entry() + 7200) overdue++;
        continue;
      }
      if (o.gap() || o.ai() == null) continue;
      int t = o.technical().side(), a = o.ai().side();
      String kind =
          t == 0
              ? (a == 0 ? "BOTH_FLAT" : "AI_ONLY")
              : a == 0 ? "DECLINED" : a == t ? "ALIGNED" : "OPPOSED";
      samples.computeIfAbsent(kind, k -> new Sample()).add(o);
    }
    // Include ended capture windows through the current boundary. The newest entry can be in the
    // future.
    Long missing = null;
    if (overall && !rows.isEmpty())
      missing = Math.max(0L, (Math.max(last, now - now % 300) - first) / 300 + 1 - rows.size());
    return new ForwardAudit(
        rows.isEmpty() ? null : last,
        missing,
        overdue,
        absent,
        declines,
        directional,
        samples.entrySet().stream().map(e -> e.getValue().result(e.getKey())).toList());
  }
}
