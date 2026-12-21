package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Outcome;
import ai.tradepilot.backtest.forward.ForwardModel.Result;
import ai.tradepilot.backtest.forward.ForwardModel.Snapshot;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The shadow ranking frozen with each forward observation (ADR-0108): which role (sweep, breakout,
 * recheck) research policy v1 would have picked, from the last 30 days' resolved observations only.
 * Never inspects the future outcome when ranking and never places a trade.
 *
 * @param version policy version (1)
 * @param entry entry time, epoch seconds
 * @param expires when the pick lapses (a recheck waits 15 minutes)
 * @param regime the market regime at capture
 * @param high the 20-bar high
 * @param low the 20-bar low
 * @param target the point target
 * @param ranked every candidate with its reason
 * @param choice SWEEP, BREAKOUT, RECHECK, WATCH or PASS
 * @param side 1 long, -1 short, 0 none
 */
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
  static final int MIN_HISTORY = 30;

  /**
   * One ranked option: role, side, past examples, their mean stressed points, room left after costs
   * and target, and ELIGIBLE or why not.
   */
  public record Candidate(
      String role, int side, int samples, Double stressedMean, Double room, String reason) {}

  /** Past resolved results of one role and side in the same regime. */
  record History(String role, int side, int n, double mean) {}

  /**
   * Ranks a snapshot against observations resolved by the cutoff in the previous 30 days.
   *
   * @param db database access
   * @param symbol instrument
   * @param cutoff the capture time; nothing resolved later is read
   * @param f the snapshot
   * @return the frozen selection
   */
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

  /** Picks the best eligible candidate, else a range-edge watch, else pass. */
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

  /**
   * Rates one role: AI conflict, fragile breakout, unrated, cost shortfall, sparse, weak or
   * eligible.
   */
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
                        : h.n() < MIN_HISTORY
                            ? "SPARSE"
                            : h.mean() <= 0 ? "WEAK_STRESS" : "ELIGIBLE";
    return new Candidate(role, side, h.n(), h.n() == 0 ? null : h.mean(), room, reason);
  }

  /** The pick's result from the scored outcome (flat for a watch or pass). */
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
