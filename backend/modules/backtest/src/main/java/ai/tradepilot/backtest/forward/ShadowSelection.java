package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Outcome;
import ai.tradepilot.backtest.forward.ForwardModel.Result;
import ai.tradepilot.backtest.forward.ForwardModel.Snapshot;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Frozen at capture. Never inspect the future outcome when ranking. */
public record ShadowSelection(
    int version,
    long entry,
    long expires,
    String regime,
    double high,
    double low,
    double target,
    List<Candidate> ranked,
    String choice,
    int side) {
  public record Candidate(
      String role, int side, int samples, Double stressedMean, Double room, String reason) {}

  record History(String role, int side, int n, double mean) {}

  static ShadowSelection capture(JdbcClient db, String symbol, Instant cutoff, Snapshot f) {
    if (f.sweep() == 0 && f.breakout() == 0) return select(f, List.of());
    var history =
        db.sql(
                """
                SELECT role,side,count(*),avg(points)
                FROM forward_evidence f CROSS JOIN LATERAL (
                VALUES ('SWEEP',(snapshot->>'sweep')::int,(outcome->'technical'->>'stressed')::float8),
                ('BREAKOUT',(snapshot->>'breakout')::int,(outcome->'breakout'->>'stressed')::float8),
                ('RECHECK',(snapshot->>'sweep')::int,(outcome->'recheck'->'result'->>'stressed')::float8)
                ) h(role,side,points)
                WHERE symbol=? AND entry_at>=? AND entry_at<? AND resolved_at<=?
                AND snapshot->>'version'='1' AND snapshot->>'regime'=? AND outcome->>'gap'='false'
                AND side<>0 AND points IS NOT NULL
                AND (selection IS NULL OR selection->>'version'='1')
                GROUP BY role,side
                """)
            .params(
                symbol,
                Timestamp.from(cutoff.minusSeconds(30 * 86400L)),
                Timestamp.from(cutoff),
                Timestamp.from(cutoff),
                f.regime())
            .query((r, i) -> new History(r.getString(1), r.getInt(2), r.getInt(3), r.getDouble(4)))
            .list();
    return select(f, history);
  }

  static ShadowSelection select(Snapshot f, List<History> history) {
    List<Candidate> options = new ArrayList<>();
    if (f.sweep() != 0)
      options.add(rate(f, history, f.ai() != null && f.ai() == 0 ? "RECHECK" : "SWEEP", f.sweep()));
    if (f.breakout() != 0) options.add(rate(f, history, "BREAKOUT", f.breakout()));
    options.sort(
        Comparator.comparing((Candidate c) -> !c.reason().equals("ELIGIBLE"))
            .thenComparing(
                Candidate::stressedMean, Comparator.nullsLast(Comparator.reverseOrder())));
    Candidate best = options.isEmpty() ? null : options.getFirst();
    boolean use = best != null && best.reason().equals("ELIGIBLE");
    String role = use ? best.role() : f.watch() != 0 ? "WATCH" : "PASS";
    int side = use ? best.side() : f.watch();
    return new ShadowSelection(
        1,
        f.entry(),
        f.entry() + (role.equals("RECHECK") ? 900 : 0),
        f.regime(),
        f.high(),
        f.low(),
        f.target(),
        List.copyOf(options),
        role,
        side);
  }

  private static Candidate rate(Snapshot f, List<History> past, String role, int side) {
    var h =
        past.stream()
            .filter(x -> x.side() == side && x.role().equals(role))
            .findFirst()
            .orElse(new History(role, side, 0, 0));
    Double estimate = side == 1 ? f.up() : f.down();
    Double room = estimate == null ? null : estimate - f.friction() - f.target();
    String reason =
        f.ai() != null && f.ai() != side && !role.equals("RECHECK")
            ? "AI_CONFLICT"
            : role.equals("BREAKOUT") && f.fragile()
                ? "FRAGILE"
                : room == null
                    ? "UNRATED"
                    : room < 0
                        ? "COST_SHORTFALL"
                        : h.n() < 30 ? "SPARSE" : h.mean() <= 0 ? "WEAK_STRESS" : "ELIGIBLE";
    return new Candidate(role, side, h.n(), h.n() == 0 ? null : h.mean(), room, reason);
  }

  Result score(Outcome o) {
    return result(choice, o);
  }

  static Result result(String role, Outcome o) {
    return switch (role) {
      case "SWEEP" -> o.technical();
      case "BREAKOUT" -> o.breakout();
      case "RECHECK" -> o.recheck() == null ? null : o.recheck().result();
      case "WATCH", "PASS" -> new Result(0, 0, 0);
      default -> null;
    };
  }
}
