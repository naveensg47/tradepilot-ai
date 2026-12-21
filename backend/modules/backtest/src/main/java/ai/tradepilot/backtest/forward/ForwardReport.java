package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Outcome;
import ai.tradepilot.backtest.forward.ForwardModel.Result;
import ai.tradepilot.backtest.forward.ForwardModel.Snapshot;
import java.util.List;

/** Aggregate points per paired decision. Private account outcomes are a separate population. */
public record ForwardReport(
    String symbol,
    int days,
    long asOf,
    int minPairs,
    int minChanges,
    List<Group> groups,
    List<Observation> recent,
    Account account,
    Health health,
    List<Path> paths,
    RollingReview rolling,
    List<Timing> timing,
    ShadowReview shadow,
    AdaptiveReview adaptive) {
  public record Timing(
      String route,
      String mode,
      String result,
      int samples,
      int paperClosed,
      Double paperR,
      int exchangeClosed,
      Double realized,
      Double decisionCheck,
      Double checkFillP95,
      Double decisionFill) {}

  public record Path(
      String verdict, String route, String mode, int checks, int allowed, int opened, int closed) {}

  /** Overall for the requested window. Times are epoch seconds. */
  public record Health(
      Long lastCapture,
      Long lastBarClose,
      Long lastVerdict,
      int marketClosed,
      int noSource,
      int otherAbsent,
      int maturing,
      int retryWindow,
      int overdue) {}

  public record Observation(Long decisionId, Snapshot forecast, Outcome outcome) {}

  public record Account(
      int accepted,
      int rejected,
      int missed,
      int paperExpired,
      int closed,
      Double paperR,
      Double netR,
      Double stressedR,
      int plansExpired,
      int invalidated) {}

  public record Group(
      String dimension,
      String label,
      int captured,
      int pending,
      int gaps,
      int paired,
      int watched,
      int confirmed,
      int watchScored,
      int fragile,
      int failedFragile,
      int firm,
      int failedFirm,
      int qualified,
      int below,
      Double qualifiedMean,
      Double belowMean,
      List<Role> roles,
      ForwardAudit audit,
      AiStudy study) {}

  public record Role(
      String name,
      int fills,
      int changes,
      Double mean,
      Double stressed,
      double drawdown,
      double stressedDrawdown,
      String review) {}

  static final class Curve {
    int fills, changes;
    double net, stress, peak, stressPeak, drawdown, stressDrawdown;

    void add(Result r, Result base) {
      if (r.side() != 0) fills++;
      if (!r.equals(base)) changes++;
      net += r.net();
      stress += r.stressed();
      peak = Math.max(peak, net);
      stressPeak = Math.max(stressPeak, stress);
      drawdown = Math.max(drawdown, peak - net);
      stressDrawdown = Math.max(stressDrawdown, stressPeak - stress);
    }
  }

  static Double mean(double total, int n) {
    return n == 0 ? null : total / n;
  }

  static Group aggregate(
      String dimension,
      String label,
      List<Observation> rows,
      int minPairs,
      int minChanges,
      long now) {
    int pending = 0,
        gaps = 0,
        paired = 0,
        watched = 0,
        confirmed = 0,
        watchScored = 0,
        fragile = 0,
        failedFragile = 0,
        firm = 0,
        failedFirm = 0,
        qualified = 0,
        below = 0;
    double roomNet = 0, belowNet = 0;
    Curve baseline = new Curve(), ai = new Curve(), veto = new Curve(), advice = new Curve();
    for (var row : rows) {
      var f = row.forecast();
      var o = row.outcome();
      if (f.watch() != 0) watched++;
      if (o == null) {
        pending++;
        continue;
      }
      if (o.gap()) {
        gaps++;
        continue;
      }
      if (o.watchConfirmed() != null) {
        watchScored++;
        if (o.watchConfirmed()) confirmed++;
      }
      if (o.failed() != null) {
        if (f.fragile()) {
          fragile++;
          if (o.failed()) failedFragile++;
        } else {
          firm++;
          if (o.failed()) failedFirm++;
        }
      }
      // One candidate per close. Sweeps have priority over breakouts.
      Result candidate = f.sweep() != 0 ? o.technical() : o.breakout();
      Double move = candidate.side() == 1 ? f.up() : f.down();
      if (candidate.side() != 0 && move != null) {
        if (move >= f.target() + f.friction()) {
          qualified++;
          roomNet += candidate.net();
        } else {
          below++;
          belowNet += candidate.net();
        }
      }
      if (o.ai() == null) continue;
      paired++;
      baseline.add(o.technical(), o.technical());
      ai.add(o.ai(), o.technical());
      veto.add(o.veto(), o.technical());
      advice.add(o.advisory(), o.technical());
    }
    int count = paired, missing = gaps;
    var models = new java.util.LinkedHashMap<String, Curve>();
    models.put("Technical", baseline);
    models.put("AI", ai);
    models.put("Veto", veto);
    models.put("Advisory", advice);
    var roles =
        models.entrySet().stream()
            .map(e -> {
              var c = e.getValue();
              String reason =
                  c == baseline
                      ? "BASELINE"
                      : missing > 0
                          ? "GAPS"
                          : count < minPairs || c.changes < minChanges
                              ? "SPARSE"
                              : c.net <= 0 || c.stress <= 0
                                  ? "NONPOSITIVE"
                                  : c.net <= baseline.net || c.stress <= baseline.stress
                                      ? "NO_GAIN"
                                      : c.drawdown > baseline.drawdown
                                              || c.stressDrawdown > baseline.stressDrawdown
                                          ? "DRAWDOWN"
                                          : "REVIEW_ONLY";
              return new Role(
                  e.getKey(),
                  c.fills,
                  c.changes,
                  mean(c.net, count),
                  mean(c.stress, count),
                  c.drawdown,
                  c.stressDrawdown,
                  reason);
            })
            .toList();
    return new Group(
        dimension,
        label,
        rows.size(),
        pending,
        gaps,
        paired,
        watched,
        confirmed,
        watchScored,
        fragile,
        failedFragile,
        firm,
        failedFirm,
        qualified,
        below,
        mean(roomNet, qualified),
        mean(belowNet, below),
        roles,
        ForwardAudit.summarize(rows, now, "overall".equals(dimension)),
        AiStudy.summarize(rows));
  }
}
