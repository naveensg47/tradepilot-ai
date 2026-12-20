package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardReport.Observation;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** ADR 0105. Conditional, overlapping observations in points. */
public record AiStudy(
    List<Band> bands,
    Map<String, Integer> states,
    int comparable,
    int passedWins,
    int avoidedLosses,
    Double immediate,
    Double delayed,
    Double immediateStress,
    Double delayedStress) {
  public record Band(
      int rating, int count, int positive, double mean, double stressed, double delta) {}

  private static final class Bucket {
    int n, wins;
    double net, stress, delta;

    void add(ForwardModel.Outcome o) {
      n++;
      if (o.ai().net() > 0) wins++;
      net += o.ai().net();
      stress += o.ai().stressed();
      delta += o.ai().net() - o.technical().net();
    }

    Band band(int rating) {
      return new Band(rating, n, wins, net / n, stress / n, delta / n);
    }
  }

  static AiStudy summarize(List<Observation> rows) {
    var bands = new TreeMap<Integer, Bucket>();
    var states = new TreeMap<String, Integer>();
    int n = 0, wins = 0, losses = 0;
    double immediate = 0, delayed = 0, stress = 0, laterStress = 0;
    for (var row : rows) {
      var o = row.outcome();
      if (o == null || o.gap() || o.ai() == null) continue;
      if (o.ai().side() != 0) {
        Integer rating = row.forecast().conviction();
        bands
            .computeIfAbsent(
                rating == null || rating < 1 || rating > 5 ? 0 : rating, k -> new Bucket())
            .add(o);
      }
      if (o.ai().side() != 0 || o.technical().side() == 0) continue;
      var follow = o.recheck();
      states.merge(follow == null ? "LEGACY" : follow.state(), 1, Integer::sum);
      if (follow == null || follow.result() == null) continue;
      n++;
      var base = o.technical();
      if (base.net() > 0) wins++;
      if (base.net() < 0) losses++;
      immediate += base.net();
      stress += base.stressed();
      delayed += follow.result().net();
      laterStress += follow.result().stressed();
    }
    return new AiStudy(
        bands.entrySet().stream().map(e -> e.getValue().band(e.getKey())).toList(),
        states,
        n,
        wins,
        losses,
        ForwardReport.mean(immediate, n),
        ForwardReport.mean(delayed, n),
        ForwardReport.mean(stress, n),
        ForwardReport.mean(laterStress, n));
  }
}
